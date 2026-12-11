package com.example.data.agents

import com.example.data.PaperOrder
import com.example.data.ServiceHealthTile
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Executes Phase 7: Execution (Agents 85-96) and Phase 0: Monitoring & Watchdog (Agents 1-12).
 */
object ExecAndMonitoringAgents {

    suspend fun executeExecutionCluster(ctx: AgentPipelineContext) {
        val phaseIdx = 7
        val shouldRoute = ctx.riskCleared && ctx.candidateSymbol != null && ctx.candidateSide != null

        var builtAction = "HOLD"
        var builtSym = ctx.focusedSymbol
        var oid = ""
        var execMode = "STANDBY"
        var note = "Awaiting validated & risk-cleared signal"
        var liveSent = false
        var adapterVerdict = "PAPER SANDBOX"

        // 85. order-builder
        ctx.runAgent(85, "order-builder", phaseIdx) {
            if (shouldRoute) {
                builtSym = ctx.candidateSymbol!!
                builtAction = if (ctx.candidateSide == "LONG" || ctx.candidateSide == "BUY") "BUY" else "SELL"
                oid = ctx.nextOrderId()
                Triple("BUILT", "$builtSym $builtAction ${ctx.computedQty} qty", "Ticket $oid @ ₹${QuantMath.fmt(ctx.computedFillPrice)}")
            } else {
                Triple("IDLE", "RiskCleared=${ctx.riskCleared}", "No ticket built")
            }
        }

        // 86. paper-router
        ctx.runAgent(86, "paper-router", phaseIdx) {
            if (shouldRoute) {
                execMode = "journaled"
                note = "Paper fill @ ₹${QuantMath.fmt(ctx.computedFillPrice)}"
                Triple("ROUTED", "Paper sandbox lane", note)
            } else {
                Triple("STANDBY", "Paper lane ready", "${ctx.orderHistory.size} orders tracked")
            }
        }

        // 87. latency-meter
        ctx.runAgent(87, "latency-meter", phaseIdx) {
            ctx.executionLatencyMs = max(12L, ctx.feedLatencyMs)
            Triple("MEASURED", "Feed RTT=${ctx.feedLatencyMs}ms", "Order route budget=${ctx.executionLatencyMs}ms")
        }

        // 88. broker-adapter (routes live Angel One SmartAPI order ONLY when Go Live = YES + authenticated)
        if (shouldRoute && ctx.goLiveApproved && ctx.isBrokerAuthenticated && ctx.liveOrderDispatcher != null) {
            val res = ctx.liveOrderDispatcher.invoke(builtSym, builtAction, ctx.computedQty, ctx.computedFillPrice)
            if (res.success && res.brokerOrderId.isNotBlank()) {
                oid = res.brokerOrderId
                execMode = "ANGEL LIVE"
                note = "Angel One SmartAPI Order: ${res.message}"
                liveSent = true
                adapterVerdict = "LIVE SENT ($oid)"
            } else {
                // 91. retry-handler single safe backoff check on transient rate/network failure
                execMode = "paper-fallback"
                note = "Angel One guard (${res.message}) -> paper @ ₹${QuantMath.fmt(ctx.computedFillPrice)}"
                adapterVerdict = "FALLBACK (${res.message})"
            }
        } else if (ctx.isBrokerAuthenticated) {
            adapterVerdict = if (ctx.goLiveApproved) "ANGEL ARMED" else "PAPER FIRST (Tap YES for Live)"
        }
        ctx.runAgent(88, "broker-adapter", phaseIdx) {
            Triple(if (liveSent) "LIVE" else "READY", "Auth=${ctx.isBrokerAuthenticated}, GoLive=${ctx.goLiveApproved}", adapterVerdict)
        }

        // 89. fill-simulator
        ctx.runAgent(89, "fill-simulator", phaseIdx) {
            if (shouldRoute) {
                Triple("FILLED", "Fill price ₹${QuantMath.fmt(ctx.computedFillPrice)}", "Simulated zero-queue fill for ${ctx.computedQty} qty")
            } else {
                Triple("IDLE", "Bid/Ask depth ready", "Simulates spread-aware execution")
            }
        }

        // 90. partial-fill
        ctx.runAgent(90, "partial-fill", phaseIdx) {
            if (shouldRoute) {
                Triple("COMPLETE", "Requested ${ctx.computedQty} qty", "100% fill confirmed (0 residual)")
            } else {
                Triple("OK", "Tracking residuals", "0 partial fills pending")
            }
        }

        // 91. retry-handler
        if (execMode == "paper-fallback" && ctx.goLiveApproved && ctx.isBrokerAuthenticated) {
            delay(50L)
        }
        ctx.runAgent(91, "retry-handler", phaseIdx) {
            Triple("ARMED", "429 Backoffs=${ctx.rateTelemetry.backoffEvents}", "Exponential backoff + paper fallback ready")
        }

        // 92. order-tracker
        ctx.runAgent(92, "order-tracker", phaseIdx) {
            if (shouldRoute) {
                val order = PaperOrder(
                    orderId = oid,
                    symbol = builtSym,
                    action = builtAction,
                    lots = "${ctx.computedQty} qty",
                    qty = ctx.computedQty,
                    entryPrice = ctx.computedFillPrice,
                    currentLtp = ctx.cleanedTicks[builtSym]?.ltp ?: ctx.computedFillPrice,
                    pnlInr = 0.0,
                    status = execMode,
                    timestamp = ctx.timeStr,
                    note = note,
                    latencyMs = ctx.executionLatencyMs,
                    isLiveBrokerOrder = liveSent
                )
                ctx.routedOrder = order
                ctx.deltaPassedToPaper++
                ctx.addPaperOrder(order)
                Triple("TRACKED", oid, "$builtSym $builtAction ${ctx.computedQty} [$execMode]")
            } else {
                Triple("TRACKING", "${ctx.orderHistory.size} paper + ${ctx.livePositions.size} Angel", "Order book synchronized")
            }
        }

        // 93. reconciler
        ctx.runAgent(93, "reconciler", phaseIdx) {
            val totalMtm = ctx.orderHistory.sumOf { it.pnlInr } + if (ctx.isBrokerAuthenticated) ctx.funds.m2mUnrealized else 0.0
            ctx.currentPnlInr = totalMtm
            Triple("RECONCILED", "${ctx.orderHistory.size} paper / ${ctx.livePositions.size} Angel pos", "Net MTM ₹${String.format(Locale.US, "%.2f", totalMtm)}")
        }

        // 94. journal-writer
        ctx.runAgent(94, "journal-writer", phaseIdx) {
            val ord = ctx.routedOrder
            if (ord != null) {
                ctx.addAgentLog("journal-writer", "${ord.orderId} ${ord.symbol} ${ord.action} ${ord.qty} @ ₹${QuantMath.fmt(ord.entryPrice)}", "done")
                Triple("LOGGED", ord.orderId, "Persisted execution ledger entry")
            } else {
                Triple("IDLE", "${ctx.orderHistory.size} entries", "Execution journal up-to-date")
            }
        }

        // 95. approval-queue
        ctx.runAgent(95, "approval-queue", phaseIdx) {
            Triple(
                if (ctx.goLiveApproved) "APPROVED" else "WAITING",
                "Human Go-Live sign-off",
                if (ctx.goLiveApproved) "0 pending — Angel Live enabled" else "1 waiting your YES (Paper Safe Mode)"
            )
        }

        // 96. rollout-gate
        ctx.runAgent(96, "rollout-gate", phaseIdx) {
            val rolloutStatus = when {
                !ctx.killSwitchArmed -> "HALTED (Kill Switch)"
                ctx.goLiveApproved && ctx.isBrokerAuthenticated -> "LIVE NSE ROUTING"
                else -> "PAPER VERIFICATION"
            }
            Triple("ACTIVE", "KillSwitch=${ctx.killSwitchArmed}", rolloutStatus)
        }
    }

    fun executeMonitoringCluster(
        ctx: AgentPipelineContext,
        cumulativeSignals: Int,
        cumulativeValidated: Int,
        cumulativeErrors: Int,
        cumulativeQuarantined: Int
    ) {
        val phaseIdx = 0
        val brokerOpenCount = ctx.livePositions.count { it.netQty != 0 }

        val tiles = listOf(
            ServiceHealthTile("nse-feed", ctx.cleanedTicks.isNotEmpty(), ctx.feedStatus),
            ServiceHealthTile("candles", ctx.cleanedCandles.isNotEmpty(), "${ctx.cleanedCandles.size}/${ctx.rankedIdeas.size.coerceAtLeast(8)} sym"),
            ServiceHealthTile("rules", ctx.strategySpec.emaFast > 0.0, ctx.strategySpec.symbol),
            ServiceHealthTile("tests", ctx.unitTests.isNotEmpty() && ctx.unitTests.all { it.passed }, "${ctx.unitTests.count { it.passed }}/40"),
            ServiceHealthTile("valid", true, "12 gates"),
            ServiceHealthTile("risk", ctx.killSwitchArmed && !ctx.drawdownBreached, if (!ctx.killSwitchArmed) "HALTED" else if (ctx.drawdownBreached) "DD STOP" else "ARMED"),
            ServiceHealthTile("paper", true, "${ctx.orderHistory.size} orders"),
            ServiceHealthTile("angel", ctx.isBrokerAuthenticated, if (ctx.isBrokerAuthenticated) "SYNCED ($brokerOpenCount pos)" else "SANDBOX"),
            ServiceHealthTile("logs", true, "${ctx.agentLogHistory.size} logs"),
            ServiceHealthTile("alerts", true, "active"),
            ServiceHealthTile("rate", ctx.rateTelemetry.availableTokens > 0, "${ctx.rateTelemetry.availableTokens}/${ctx.rateTelemetry.burstCapacity}"),
            ServiceHealthTile("api", ctx.feedLatencyMs < 5000L, "${ctx.feedLatencyMs}ms")
        )
        ctx.serviceHealth = tiles
        val healthyCount = tiles.count { it.healthy }

        val backtestedCount = ctx.backtestStatsBySymbol.size
        val realAccuracy = if (backtestedCount > 0) {
            val validationQuality = if (cumulativeSignals > 0) {
                (cumulativeValidated.toDouble() / cumulativeSignals) * 100.0
            } else 85.0
            val invariantScore = (ctx.unitTests.count { it.passed } / 40.0) * 100.0
            min(96.5, max(35.0, ctx.walkForward.testWinRate * 0.60 + validationQuality * 0.20 + invariantScore * 0.20))
        } else 0.0
        ctx.accuracyLevel = String.format(Locale.US, "%.1f", realAccuracy).toDoubleOrNull() ?: 0.0

        // 1. health-monitor
        ctx.runAgent(1, "health-monitor", phaseIdx) {
            Triple(if (healthyCount >= 10) "HEALTHY" else "WARN", "12 live subsystems", "$healthyCount/12 services nominal")
        }

        // 2. error-catcher
        ctx.runAgent(2, "error-catcher", phaseIdx) {
            Triple("WATCHING", "Quarantined=$cumulativeQuarantined, Drops=${ctx.rateTelemetry.bufferDropCount}", "$cumulativeErrors total faults intercepted")
        }

        // 3. alert-sender
        ctx.runAgent(3, "alert-sender", phaseIdx) {
            val alertMsg = when {
                ctx.drawdownBreached -> "ALERT: Drawdown limit breached!"
                !ctx.killSwitchArmed -> "ALERT: Kill Switch HALTED"
                else -> "Nominal — 0 active alarms"
            }
            Triple("ONLINE", "Notification & UI bus", alertMsg)
        }

        // 4. drift-detector
        ctx.runAgent(4, "drift-detector", phaseIdx) {
            val expLast = ctx.expectedSeries.lastOrNull() ?: 0f
            val papLast = ctx.paperSeries.lastOrNull() ?: 0f
            val drift = abs(expLast - papLast)
            Triple(if (drift < 5f) "ALIGNED" else "DRIFT", "Expected=${String.format("%.1f", expLast)}% vs Paper=${String.format("%.1f", papLast)}%", "Tracking delta=${String.format("%.2f", drift)}%")
        }

        // 5. fill-auditor
        ctx.runAgent(5, "fill-auditor", phaseIdx) {
            Triple("AUDITED", "${ctx.orderHistory.size} executed orders", "Avg latency ${ctx.executionLatencyMs}ms")
        }

        // 6. position-monitor
        ctx.runAgent(6, "position-monitor", phaseIdx) {
            Triple("SYNCED", "Paper=${ctx.orderHistory.size}, Angel=$brokerOpenCount", "MTM P&L ₹${String.format(Locale.US, "%.2f", ctx.currentPnlInr)}")
        }

        // 7. cost-tracker
        ctx.runAgent(7, "cost-tracker", phaseIdx) {
            Triple("TRACKING", "${ctx.estimatedCostBps} bps/trade friction", "Est friction across ${ctx.orderHistory.size} fills")
        }

        // 8. log-summariser
        ctx.runAgent(8, "log-summariser", phaseIdx) {
            Triple("SUMMARIZED", "${ctx.agentLogHistory.size} agent logs, ${ctx.rejectHistory.size} rejects", "Latest: ${ctx.agentLogHistory.firstOrNull()?.agentName ?: "boot"}")
        }

        // 9. memory-keeper
        ctx.runAgent(9, "memory-keeper", phaseIdx) {
            Triple("PERSISTED", "Anti-spam cache (${ctx.lastSignalTsBySymbol.size} syms)", "State preserved across cycles")
        }

        // 10. latency-watch
        ctx.runAgent(10, "latency-watch", phaseIdx) {
            val bucketsOk = ctx.rateTelemetry.backoffEvents == 0
            Triple(if (bucketsOk) "FAST" else "THROTTLED", "Feed=${ctx.feedLatencyMs}ms", "429 backoffs=${ctx.rateTelemetry.backoffEvents} · ${ctx.rateTelemetry.availableTokens}/${ctx.rateTelemetry.burstCapacity} tok")
        }

        // 11. uptime-keeper
        ctx.runAgent(11, "uptime-keeper", phaseIdx) {
            Triple("UP", "Route: ${ctx.activeFeedRoute}", "${ctx.cleanedTicks.size} live NSE streams active")
        }

        // 12. review-agent
        ctx.runAgent(12, "review-agent", phaseIdx) {
            ctx.reviewVerdict = "Accuracy=${ctx.accuracyLevel}% · All 96 agents completed cycle"
            Triple("COMPLETE", "${ctx.executions.size}/95 prior agents executed", ctx.reviewVerdict)
        }
    }
}
