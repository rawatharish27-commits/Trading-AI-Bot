package com.example.data

import com.example.broker.AccountFunds
import com.example.broker.BrokerOrderResult
import com.example.broker.BrokerPosition
import com.example.broker.HistoricalCandle
import com.example.broker.LiveTick
import com.example.broker.RateLimitTelemetry
import com.example.data.agents.AgentExecutionResult
import com.example.data.agents.AgentPipelineContext
import com.example.data.agents.DataAndResearchAgents
import com.example.data.agents.ExecAndMonitoringAgents
import com.example.data.agents.StrategyAndBacktestAgents
import com.example.data.agents.ValidationAndRiskAgents
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class AgentEngine {
    private var totalAgentRuns = 0
    private var totalSignalsChecked = 0
    private var totalRejectedValidation = 0
    private var totalValidated = 0
    private var totalStoppedAtRisk = 0
    private var totalPassedToPaper = 0
    private var totalErrorsCaught = 0
    private var totalQuarantined = 0
    private var orderCounter = 2001

    private val gateRejectCounts = mutableMapOf<String, Int>()
    private val rejectHistory = ArrayDeque<RejectLogEntry>(25)
    private val riskHistory = ArrayDeque<RiskLogEntry>(25)
    private val orderHistory = ArrayDeque<PaperOrder>(30)
    private val agentLogHistory = ArrayDeque<AgentLogEntry>(40)
    private val lastSignalSideBySymbol = mutableMapOf<String, String>()
    private val lastSignalTsBySymbol = mutableMapOf<String, Long>()
    private val lastEvaluatedCandleTsBySymbol = mutableMapOf<String, Long>()
    private val lastEvaluatedLtpBySymbol = mutableMapOf<String, Double>()
    private val lastQuarantineTsBySymbol = mutableMapOf<String, Long>()
    private val expectedSeries = mutableListOf<Float>()
    private val paperSeries = mutableListOf<Float>()

    private var lastExecutions: Map<Int, AgentExecutionResult> = emptyMap()

    private val gateDescriptions = listOf(
        "signal-checker" to "Verifies NSE EMA(9/21) alignment & RSI(14) momentum edge",
        "data-freshness" to "Requires live NSE tick age < 60,000ms",
        "duplicate-guard" to "Blocks repeat orders on same NSE stock within 45s",
        "session-gate" to "Checks NSE IST market window or paper test permission",
        "news-gate" to "Detects extreme ATR volatility spikes > 3% of spot",
        "spread-gate" to "Blocks fills if NSE bid/ask spread exceeds maxSpreadBps",
        "schema-check" to "Validates non-zero NSE OHLCV & exchange token payload",
        "sanity-bounds" to "Checks LTP within 5% of 20-candle moving average",
        "conflict-resolver" to "Prevents opposing BUY/SELL orders colliding on symbol",
        "replay-tester" to "Confirms out-of-sample walk-forward win rate >= 44%",
        "explain-agent" to "Requires quantitative algorithmic rationale string",
        "reject-logger" to "Audits and logs every gate decision cleanly"
    )

    val agentGroups = listOf(
        AgentGroup(
            1, "Monitoring", "01", 12, "ONLINE",
            "Watchdog, drift-detector, error-catcher, latency-watch",
            listOf("health-monitor", "error-catcher", "alert-sender", "drift-detector", "fill-auditor", "position-monitor", "cost-tracker", "log-summariser", "memory-keeper", "latency-watch", "uptime-keeper", "review-agent")
        ),
        AgentGroup(
            2, "Market Data", "02", 12, "NSE LIVE",
            "NSE SmartStream tick collector, 15m candle builder, quarantine",
            listOf("tick-collector", "candle-builder", "gap-fixer", "data-validator", "session-tagger", "timezone-sync", "news-calendar", "symbol-mapper", "spread-watcher", "volume-profiler", "feed-failover", "archive-writer")
        ),
        AgentGroup(
            3, "Research", "03", 12, "SCANNING",
            "EMA/RSI/SMA50/ATR indicators, NSE regime detector, edge ranker",
            listOf("seasonality-check", "correlation-map", "regime-detector", "pattern-scanner", "news-reader", "idea-miner", "volatility-profiler", "feature-builder", "paper-digest", "research-log", "bias-checker", "edge-ranker")
        ),
        AgentGroup(
            4, "Strategy", "04", 12, "ACTIVE",
            "Rule spec compiler, 40 unit invariant tests, version keeper",
            listOf("rule-writer", "spec-checker", "param-mapper", "entry-coder", "exit-coder", "filter-builder", "doc-writer", "unit-tester", "code-reviewer", "refactor-agent", "dependency-watch", "version-keeper")
        ),
        AgentGroup(
            5, "Backtest", "05", 12, "RUNNING",
            "NSE walk-forward split (70/30), ATR targets & STT slippage model",
            listOf("backtest-runner", "cost-modeller", "slippage-sim", "param-sweeper", "regime-splitter", "monte-carlo", "walk-forward", "overfit-detector", "sample-counter", "report-builder", "result-archiver", "curve-plotter")
        ),
        AgentGroup(
            6, "Validation", "06", 12, "ENFORCING",
            "12 deterministic code gates filtering every NSE AI signal",
            gateDescriptions.map { it.first }
        ),
        AgentGroup(
            7, "Risk & Limits", "07", 12, "GUARDED",
            "12 hard INR risk limits, position sizer, master kill switch",
            listOf("leverage-guard", "daily-stop", "drawdown-watch", "margin-check", "correlation-cap", "stop-enforcer", "weekend-gate", "kill-switch", "risk-report", "limit-auditor", "position-sizer", "exposure-cap")
        ),
        AgentGroup(
            8, "Paper Exec", "08", 12, "READY",
            "Order builder, Angel One router, demo fill, MTM reconciler",
            listOf("order-builder", "paper-router", "latency-meter", "broker-adapter", "fill-simulator", "partial-fill", "retry-handler", "order-tracker", "reconciler", "journal-writer", "approval-queue", "rollout-gate")
        )
    )

    suspend fun processCycle(
        selectedSymbol: String,
        ticks: Map<String, LiveTick>,
        candlesBySymbol: Map<String, List<HistoricalCandle>>,
        riskConfig: RiskConfig,
        killSwitchArmed: Boolean,
        goLiveApproved: Boolean,
        isBrokerAuthenticated: Boolean,
        funds: AccountFunds,
        feedStatus: String,
        feedLatencyMs: Long,
        rateTelemetry: RateLimitTelemetry,
        enabledGates: Set<String>,
        manualOrderRequest: Pair<String, String>? = null,
        liveOrderDispatcher: (suspend (String, String, Int, Double) -> BrokerOrderResult)? = null,
        livePositions: List<BrokerPosition> = emptyList()
    ): PipelineSnapshot {
        val now = System.currentTimeMillis()
        val istZone = TimeZone.getTimeZone("Asia/Kolkata")
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = istZone }.format(Date(now))
        val session = resolveIstSession()

        // Update live MTM P&L on existing paper orders from live NSE LTP
        for (i in orderHistory.indices) {
            val ord = orderHistory[i]
            val liveLtp = ticks[ord.symbol]?.ltp ?: ord.currentLtp
            val diff = if (ord.action == "BUY") liveLtp - ord.entryPrice else ord.entryPrice - liveLtp
            orderHistory[i] = ord.copy(currentLtp = liveLtp, pnlInr = diff * ord.qty)
        }

        val ctx = AgentPipelineContext(
            nowMs = now,
            timeStr = timeStr,
            session = session,
            selectedSymbol = selectedSymbol,
            rawTicks = ticks,
            rawCandles = candlesBySymbol,
            riskConfig = riskConfig,
            killSwitchArmed = killSwitchArmed,
            goLiveApproved = goLiveApproved,
            isBrokerAuthenticated = isBrokerAuthenticated,
            funds = funds,
            livePositions = livePositions,
            feedStatus = feedStatus,
            feedLatencyMs = feedLatencyMs,
            rateTelemetry = rateTelemetry,
            enabledGates = enabledGates,
            manualOrderRequest = manualOrderRequest,
            liveOrderDispatcher = liveOrderDispatcher,
            orderHistory = orderHistory,
            rejectHistory = rejectHistory,
            riskHistory = riskHistory,
            agentLogHistory = agentLogHistory,
            gateRejectCounts = gateRejectCounts,
            lastSignalSideBySymbol = lastSignalSideBySymbol,
            lastSignalTsBySymbol = lastSignalTsBySymbol,
            lastEvaluatedCandleTsBySymbol = lastEvaluatedCandleTsBySymbol,
            lastEvaluatedLtpBySymbol = lastEvaluatedLtpBySymbol,
            lastQuarantineTsBySymbol = lastQuarantineTsBySymbol,
            expectedSeries = expectedSeries,
            paperSeries = paperSeries,
            nextOrderId = { "NSE-${orderCounter++}" }
        )

        // Execute all 96 agents across 8 clusters in strict synchronized causal order:
        // 1. Market Data (13-24) -> 2. Research (25-36) -> 3. Backtest (49-60) ->
        // 4. Strategy (37-48) -> 5. Validation (61-72) -> 6. Risk (73-84) ->
        // 7. Execution (85-96) -> 8. Monitoring Watchdog (1-12)
        DataAndResearchAgents.executeMarketDataCluster(ctx)
        DataAndResearchAgents.executeResearchCluster(ctx)
        StrategyAndBacktestAgents.executeBacktestCluster(ctx)
        StrategyAndBacktestAgents.executeStrategyCluster(ctx)
        ValidationAndRiskAgents.executeValidationCluster(ctx)
        ValidationAndRiskAgents.executeRiskCluster(ctx)
        ExecAndMonitoringAgents.executeExecutionCluster(ctx)

        totalSignalsChecked += ctx.deltaSignalsChecked
        totalRejectedValidation += ctx.deltaRejectedValidation
        totalValidated += ctx.deltaValidated
        totalStoppedAtRisk += ctx.deltaStoppedAtRisk
        totalPassedToPaper += ctx.deltaPassedToPaper
        totalErrorsCaught += ctx.deltaErrorsCaught
        totalQuarantined += ctx.deltaQuarantined

        ExecAndMonitoringAgents.executeMonitoringCluster(
            ctx = ctx,
            cumulativeSignals = totalSignalsChecked,
            cumulativeValidated = totalValidated,
            cumulativeErrors = totalErrorsCaught,
            cumulativeQuarantined = totalQuarantined
        )

        totalAgentRuns += ctx.deltaAgentRuns
        lastExecutions = ctx.executions.toMap()

        val stats = SystemStats(
            agentRuns = totalAgentRuns,
            signalsChecked = totalSignalsChecked,
            rejectedByRules = totalRejectedValidation,
            paperOrders = totalPassedToPaper,
            errorsCaught = totalErrorsCaught,
            waitingForYourYes = if (goLiveApproved) 0 else 1,
            funnelSuggested = totalSignalsChecked,
            funnelRejected = totalRejectedValidation,
            funnelValidated = totalValidated,
            stoppedAtRiskRing = totalStoppedAtRisk,
            passedToPaper = totalPassedToPaper,
            quarantinedTicks = totalQuarantined,
            candleGaps = ctx.gapCount,
            serviceHealthCount = ctx.serviceHealth.count { it.healthy },
            serviceHealthTotal = 12,
            accuracyLevel = ctx.accuracyLevel,
            totalPaperPnlInr = ctx.currentPnlInr,
            expectedDriftSeries = expectedSeries.toList(),
            paperDriftSeries = paperSeries.toList()
        )

        return PipelineSnapshot(
            stats = stats,
            rankedIdeas = ctx.rankedIdeas,
            strategySpec = ctx.strategySpec,
            unitTests = ctx.unitTests,
            backtestWorkers = ctx.backtestWorkers,
            walkForward = ctx.walkForward,
            validationGates = ctx.validationGates,
            rejectLogs = rejectHistory.toList(),
            riskLimits = ctx.riskLimits,
            riskLogs = riskHistory.toList(),
            paperOrders = orderHistory.toList(),
            agentLogs = agentLogHistory.toList(),
            serviceHealth = ctx.serviceHealth,
            activeCandles = ctx.cleanedCandles[ctx.focusedSymbol].orEmpty(),
            activeSymbol = ctx.focusedSymbol,
            currentSession = session
        )
    }

    fun getLastAgentExecutions(): Map<Int, AgentExecutionResult> = lastExecutions

    fun inspectAgent(phaseIndex: Int, agentIndex: Int, snapshot: PipelineSnapshot, ticks: Map<String, LiveTick>): AgentInspection {
        val group = agentGroups[phaseIndex.coerceIn(agentGroups.indices)]
        val aIdx = agentIndex.coerceIn(group.agentNames.indices)
        val agentName = group.agentNames[aIdx]
        val agentId = phaseIndex * 12 + aIdx + 1
        val exec = lastExecutions[agentId]

        if (exec != null) {
            return AgentInspection(
                agentId = agentId,
                agentName = exec.agentName,
                phaseName = "${group.phase} ${group.name}",
                roleDescription = group.description,
                liveInput = exec.inputSummary,
                liveOutput = "${exec.outputSummary} [${exec.executionTimeUs}µs]",
                status = exec.status,
                targetTabPhase = phaseIndex
            )
        }

        val tick = ticks[snapshot.activeSymbol]
        return AgentInspection(
            agentId = agentId,
            agentName = agentName,
            phaseName = "${group.phase} ${group.name}",
            roleDescription = group.description,
            liveInput = "Awaiting first NSE sync cycle (${tick?.displaySymbol ?: snapshot.activeSymbol})",
            liveOutput = "Agent #$agentId standby",
            status = group.status,
            targetTabPhase = phaseIndex
        )
    }

    private fun resolveIstSession(): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return when (mins) {
            in (9 * 60)..(9 * 60 + 14) -> "NSE PRE-OPEN (IST)"
            in (9 * 60 + 15)..(15 * 60 + 30) -> "NSE LIVE (IST)"
            else -> "NSE POST-CLOSE (IST)"
        }
    }
}
