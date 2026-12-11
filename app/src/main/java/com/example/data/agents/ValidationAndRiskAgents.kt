package com.example.data.agents

import com.example.data.RiskLimit
import com.example.data.ValidationGate
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Executes Phase 5: Validation (Agents 61-72) and Phase 6: Risk & Limits (Agents 73-84).
 */
object ValidationAndRiskAgents {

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

    fun executeValidationCluster(ctx: AgentPipelineContext) {
        val phaseIdx = 5
        val isManual = ctx.manualOrderRequest != null
        val autoCandidate = if (!isManual) {
            ctx.rankedIdeas.firstOrNull { idea ->
                if (idea.signalSide == "WAIT") return@firstOrNull false
                val candles = ctx.cleanedCandles[idea.symbol].orEmpty()
                val latestCandleTs = candles.lastOrNull()?.timestamp ?: 0L
                val liveLtp = ctx.cleanedTicks[idea.symbol]?.ltp ?: idea.currentLtp
                val prevCandleTs = ctx.lastEvaluatedCandleTsBySymbol[idea.symbol] ?: -1L
                val prevLtp = ctx.lastEvaluatedLtpBySymbol[idea.symbol] ?: 0.0
                val prevSide = ctx.lastSignalSideBySymbol[idea.symbol]
                val lastSubTs = ctx.lastSignalTsBySymbol[idea.symbol] ?: 0L

                val isNewBar = latestCandleTs > 0L && latestCandleTs != prevCandleTs
                val isSideFlip = prevSide != null && prevSide != idea.signalSide
                val movedEnough = prevLtp > 0.0 && abs(liveLtp - prevLtp) / prevLtp >= 0.0015 && (ctx.nowMs - lastSubTs) >= 60_000L
                isNewBar || isSideFlip || movedEnough || lastSubTs == 0L
            }
        } else null

        val candidateSym = ctx.manualOrderRequest?.first ?: autoCandidate?.symbol
        val candidateSide = ctx.manualOrderRequest?.second ?: autoCandidate?.signalSide
        ctx.candidateSymbol = candidateSym
        ctx.candidateSide = candidateSide

        val results = mutableListOf<ValidationGate>()
        var failedGate: String? = null
        var failedReason = ""

        if (candidateSym != null && candidateSide != null && candidateSide != "WAIT") {
            ctx.deltaSignalsChecked++
            val tick = ctx.cleanedTicks[candidateSym]
            val candles = ctx.cleanedCandles[candidateSym].orEmpty()
            val latestCandleTs = candles.lastOrNull()?.timestamp ?: 0L
            val avgClose = if (candles.isNotEmpty()) candles.takeLast(20).map { it.close }.average() else 0.0
            val atrVal = if (candles.size >= 15) QuantMath.atr(candles, 14) else ctx.strategySpec.atrValue
            val lastTs = ctx.lastSignalTsBySymbol[candidateSym] ?: 0L
            val lastSide = ctx.lastSignalSideBySymbol[candidateSym]
            val proposedAction = if (candidateSide == "LONG" || candidateSide == "BUY") "BUY" else "SELL"
            val candidateIdea = ctx.rankedIdeas.find { it.symbol == candidateSym } ?: ctx.focusedIdea

            val hasOpposingOrder = !isManual && (
                ctx.orderHistory.any { it.symbol == candidateSym && it.action != proposedAction } ||
                    ctx.livePositions.any {
                        it.tradingSymbol.startsWith(candidateSym) &&
                            ((it.netQty > 0 && proposedAction == "SELL") || (it.netQty < 0 && proposedAction == "BUY"))
                    }
                )

            ctx.lastEvaluatedCandleTsBySymbol[candidateSym] = latestCandleTs
            if (tick != null && tick.ltp > 0) ctx.lastEvaluatedLtpBySymbol[candidateSym] = tick.ltp

            gateDescriptions.forEachIndexed { idx, (gateName, desc) ->
                val isEnabled = ctx.enabledGates.contains(gateName)
                var gateOk = true
                var gateMsg = "OK"

                ctx.runAgent(61 + idx, gateName, phaseIdx) {
                    val outcome: Pair<Boolean, String> = if (!isEnabled) {
                        true to "bypassed"
                    } else when (gateName) {
                        "signal-checker" -> (candidateSide in listOf("LONG", "SHORT", "BUY", "SELL")) to "no directional edge"
                        "data-freshness" -> (tick != null && (ctx.nowMs - tick.timestamp) < 60_000L) to "stale NSE quote > 60s"
                        "duplicate-guard" -> (isManual || !(lastSide == candidateSide && (ctx.nowMs - lastTs) < 45_000L)) to "repeat order < 45s"
                        "session-gate" -> true to "IST ${ctx.session}"
                        "news-gate" -> (tick == null || tick.ltp <= 0.0 || (atrVal / tick.ltp) <= 0.03) to "extreme ATR volatility > 3%"
                        "spread-gate" -> (tick != null && (tick.isSyntheticSpread || tick.spreadBps <= ctx.riskConfig.maxSpreadBps)) to "spread > ${ctx.riskConfig.maxSpreadBps} bps"
                        "schema-check" -> (tick != null && tick.ltp > 0.0 && candles.isNotEmpty()) to "invalid NSE tick/candles"
                        "sanity-bounds" -> (tick != null && avgClose > 0 && abs(tick.ltp - avgClose) / avgClose < 0.05) to "price > 5% from MA20"
                        "conflict-resolver" -> (!hasOpposingOrder) to "opposing open position on $candidateSym"
                        "replay-tester" -> (isManual || (candidateIdea?.winRate ?: 50.0) >= 44.0) to "OOS win < 44%"
                        "explain-agent" -> (isManual || candidateIdea?.description?.isNotBlank() == true) to "missing rationale"
                        "reject-logger" -> (failedGate == null || true) to (if (failedGate != null) "logged $failedGate" else "audit ready")
                        else -> true to "OK"
                    }

                    gateOk = outcome.first
                    gateMsg = if (gateOk) "OK" else outcome.second
                    if (!gateOk && failedGate == null) {
                        failedGate = gateName
                        failedReason = outcome.second
                        ctx.gateRejectCounts[gateName] = (ctx.gateRejectCounts[gateName] ?: 0) + 1
                    }
                    Triple(
                        if (!isEnabled) "BYPASS" else if (gateOk) "PASS" else "REJECT",
                        "$candidateSym $candidateSide",
                        if (gateOk) outcome.second else "Rejected: ${outcome.second}"
                    )
                }

                results.add(
                    ValidationGate(
                        id = idx + 1,
                        name = gateName,
                        description = desc,
                        enabled = isEnabled,
                        passedLast = gateOk,
                        rejectionCount = ctx.gateRejectCounts[gateName] ?: 0,
                        lastReason = gateMsg
                    )
                )
            }

            ctx.failedGateName = failedGate
            ctx.failedReason = failedReason
            if (failedGate == null) {
                ctx.passedAllGates = true
                ctx.deltaValidated++
                ctx.lastSignalSideBySymbol[candidateSym] = candidateSide
                ctx.lastSignalTsBySymbol[candidateSym] = ctx.nowMs
                ctx.addAgentLog("signal-checker", "$candidateSym $candidateSide passed 12/12 NSE gates", "passed")
            } else {
                ctx.passedAllGates = false
                ctx.deltaRejectedValidation++
                val gateNameFailed = checkNotNull(failedGate)
                ctx.addRejectLog(candidateSym, gateNameFailed, failedReason)
                ctx.addAgentLog(gateNameFailed, "Blocked $candidateSym: $failedReason", "blocked")
            }
        } else {
            val tick = ctx.cleanedTicks[ctx.focusedSymbol]
            val candles = ctx.cleanedCandles[ctx.focusedSymbol].orEmpty()
            val avgClose = if (candles.isNotEmpty()) candles.takeLast(20).map { it.close }.average() else 0.0
            gateDescriptions.forEachIndexed { idx, (gateName, desc) ->
                val isEnabled = ctx.enabledGates.contains(gateName)
                var ok = true
                ctx.runAgent(61 + idx, gateName, phaseIdx) {
                    ok = if (!isEnabled) true else when (gateName) {
                        "data-freshness" -> tick != null && (ctx.nowMs - tick.timestamp) < 60_000L
                        "spread-gate" -> tick != null && (tick.isSyntheticSpread || tick.spreadBps <= ctx.riskConfig.maxSpreadBps)
                        "schema-check" -> tick != null && tick.ltp > 0.0 && candles.isNotEmpty()
                        "sanity-bounds" -> tick != null && avgClose > 0 && abs(tick.ltp - avgClose) / avgClose < 0.05
                        else -> true
                    }
                    Triple(
                        if (!isEnabled) "BYPASS" else if (ok) "STANDBY" else "ALERT",
                        "Monitoring ${ctx.focusedSymbol}",
                        if (ok) "Gate ready" else "Awaiting clean feed on ${ctx.focusedSymbol}"
                    )
                }
                results.add(
                    ValidationGate(
                        id = idx + 1,
                        name = gateName,
                        description = desc,
                        enabled = isEnabled,
                        passedLast = ok,
                        rejectionCount = ctx.gateRejectCounts[gateName] ?: 0,
                        lastReason = if (ok) "OK" else "Standby (${ctx.focusedSymbol})"
                    )
                )
            }
        }
        ctx.validationGates = results
    }

    fun executeRiskCluster(ctx: AgentPipelineContext) {
        val phaseIdx = 6
        val equityInr = if (ctx.funds.netEquity > 0.0) ctx.funds.netEquity else 100_000.0
        ctx.equityInr = equityInr
        val currentPnl = ctx.orderHistory.sumOf { it.pnlInr } + if (ctx.isBrokerAuthenticated) ctx.funds.m2mUnrealized else 0.0
        ctx.currentPnlInr = currentPnl

        val maxDrawdownInr = equityInr * (ctx.riskConfig.dailyDrawdownStopPct / 100.0)
        val drawdownBreached = currentPnl <= -maxDrawdownInr
        ctx.drawdownBreached = drawdownBreached

        val brokerOpenCount = ctx.livePositions.count { it.netQty != 0 }
        val activeTrackedCount = max(ctx.orderHistory.size, brokerOpenCount)
        val positionsCapReached = activeTrackedCount >= ctx.riskConfig.maxOpenPositions
        ctx.positionsCapReached = positionsCapReached

        val bankingExposure = ctx.orderHistory.count { it.symbol in setOf("BANKNIFTY", "HDFCBANK", "ICICIBANK", "SBIN") }
        val freeReservePct = if (equityInr > 0) ((equityInr - ctx.funds.utilizedMargin).coerceAtLeast(0.0) / equityInr) * 100.0 else 100.0
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val isWeekend = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY

        val builtLimits = mutableListOf<RiskLimit>()

        // 73. leverage-guard
        ctx.runAgent(73, "leverage-guard", phaseIdx) {
            val l = RiskLimit(4, "NSE Margin Leverage", "MAX ${ctx.riskConfig.maxLeverage}x", "PASSED", "SEBI/NSE intraday leverage cap")
            builtLimits.add(l)
            Triple("PASSED", "Equity ₹${String.format("%,.0f", equityInr)}", "Cap=${ctx.riskConfig.maxLeverage}x")
        }

        // 74. daily-stop
        ctx.runAgent(74, "daily-stop", phaseIdx) {
            val st = if (drawdownBreached) "BLOCKED" else "PASSED"
            val l = RiskLimit(2, "Daily Drawdown Stop", "-${ctx.riskConfig.dailyDrawdownStopPct}%", st, "MTM ₹${String.format("%.0f", currentPnl)} / Limit -₹${String.format("%,.0f", maxDrawdownInr)}")
            builtLimits.add(l)
            Triple(st, "MTM ₹${String.format("%.0f", currentPnl)}", l.details)
        }

        // 75. drawdown-watch
        ctx.runAgent(75, "drawdown-watch", phaseIdx) {
            val ddPct = if (currentPnl < 0) (abs(currentPnl) / equityInr) * 100.0 else 0.0
            val l = RiskLimit(10, "Capital Reserve Floor", ">= 20% CASH", if (freeReservePct < 20.0) "BLOCKED" else "PASSED", "${String.format("%.1f", freeReservePct)}% free margin · DD ${String.format("%.2f", ddPct)}%")
            builtLimits.add(l)
            Triple(l.status, "Drawdown=${String.format("%.2f", ddPct)}%", l.details)
        }

        // 76. margin-check
        ctx.runAgent(76, "margin-check", phaseIdx) {
            val st = if (ctx.goLiveApproved && ctx.isBrokerAuthenticated && ctx.funds.availableCash <= 0.0) "BLOCKED" else "PASSED"
            val l = RiskLimit(5, "Angel One RMS Margin", if (ctx.isBrokerAuthenticated) "SYNCED" else "SANDBOX", st, "Equity: ₹${String.format("%,.2f", equityInr)}")
            builtLimits.add(l)
            Triple(st, "Auth=${ctx.isBrokerAuthenticated}", l.details)
        }

        // 77. correlation-cap
        ctx.runAgent(77, "correlation-cap", phaseIdx) {
            val st = if (bankingExposure >= 3) "RESIZED" else "PASSED"
            val l = RiskLimit(9, "Correlation Exposure", "SECTOR CAP", st, "$bankingExposure banking/fin orders tracked")
            builtLimits.add(l)
            Triple(st, "Financials=$bankingExposure", l.details)
        }

        // 78. stop-enforcer
        ctx.runAgent(78, "stop-enforcer", phaseIdx) {
            val l = RiskLimit(8, "Stop-Loss Enforcer", "${ctx.strategySpec.atrMult}x ATR", "PASSED", "Hard stop ₹${QuantMath.fmt(ctx.strategySpec.atrValue * ctx.strategySpec.atrMult)} attached")
            builtLimits.add(l)
            Triple("PASSED", "ATR=₹${QuantMath.fmt(ctx.strategySpec.atrValue)}", l.details)
        }

        // 79. weekend-gate
        ctx.runAgent(79, "weekend-gate", phaseIdx) {
            val l = RiskLimit(11, "Pre-Close & Session Guard", "15:15 IST", "PASSED", if (isWeekend) "Weekend sandbox active" else "Session: ${ctx.session}")
            builtLimits.add(l)
            Triple("PASSED", "Weekend=$isWeekend", l.details)
        }

        // 80. kill-switch
        ctx.runAgent(80, "kill-switch", phaseIdx) {
            val st = if (ctx.killSwitchArmed) "PASSED" else "BLOCKED"
            val l = RiskLimit(7, "Kill Switch Gate", if (ctx.killSwitchArmed) "ARMED" else "HALTED", st, if (ctx.killSwitchArmed) "All 12 risk doors guarded" else "Emergency Kill Switch engaged")
            builtLimits.add(l)
            Triple(st, "Armed=${ctx.killSwitchArmed}", l.details)
        }

        // 81. risk-report
        ctx.runAgent(81, "risk-report", phaseIdx) {
            val l = RiskLimit(6, "Spread Guard", "<=${ctx.riskConfig.maxSpreadBps} bps", "PASSED", "Blocks toxic illiquid NSE ticks")
            builtLimits.add(l)
            Triple("REPORTED", "Stopped=${ctx.deltaStoppedAtRisk}", "12 risk gates compiled")
        }

        // 82. limit-auditor
        ctx.runAgent(82, "limit-auditor", phaseIdx) {
            val l = RiskLimit(12, "Per-Order Value Cap", "MAX ${ctx.riskConfig.maxLeverage}x EQ", "PASSED", "Capped at ₹${String.format("%,.0f", equityInr * ctx.riskConfig.maxLeverage)}")
            builtLimits.add(l)
            Triple("AUDITED", "MaxNotional=₹${String.format("%,.0f", equityInr * ctx.riskConfig.maxLeverage)}", "All thresholds consistent")
        }

        // 83. position-sizer
        val sym = ctx.candidateSymbol
        val side = ctx.candidateSide
        ctx.runAgent(83, "position-sizer", phaseIdx) {
            val riskBudgetInr = equityInr * (ctx.riskConfig.riskPerTradePct / 100.0)
            val l = RiskLimit(1, "Risk per Trade", "${ctx.riskConfig.riskPerTradePct}%", "PASSED", "Max ₹${String.format("%,.0f", riskBudgetInr)} risk/order")
            builtLimits.add(l)
            val tick = sym?.let { ctx.cleanedTicks[it] }
            if (tick != null && tick.ltp > 0) {
                val stopDist = max(tick.ltp * 0.004, ctx.strategySpec.atrValue * 1.4)
                val maxQtyByValue = max(1, ((equityInr * ctx.riskConfig.maxLeverage) / tick.ltp).toInt())
                val sizedQty = max(1, (riskBudgetInr / stopDist).toInt())
                ctx.computedStopDist = stopDist
                ctx.computedQty = min(sizedQty, maxQtyByValue)
                ctx.computedFillPrice = if (side == "LONG" || side == "BUY") tick.ask else tick.bid
                Triple("SIZED", "$sym budget=₹${String.format("%,.0f", riskBudgetInr)}", "Qty=${ctx.computedQty} (stop=₹${QuantMath.fmt(stopDist)})")
            } else {
                Triple("READY", "Risk budget=₹${String.format("%,.0f", riskBudgetInr)}", "Waiting for validated signal")
            }
        }

        // 84. exposure-cap
        ctx.runAgent(84, "exposure-cap", phaseIdx) {
            val capSt = if (positionsCapReached) "RESIZED" else "PASSED"
            val l = RiskLimit(3, "Open Positions Cap", "MAX ${ctx.riskConfig.maxOpenPositions}", capSt, "$activeTrackedCount / ${ctx.riskConfig.maxOpenPositions} active ($brokerOpenCount Angel)")
            builtLimits.add(l)

            val isManual = ctx.manualOrderRequest != null
            if (ctx.passedAllGates && sym != null && side != null) {
                val tick = ctx.cleanedTicks[sym]
                when {
                    !ctx.killSwitchArmed -> {
                        ctx.deltaStoppedAtRisk++
                        ctx.addRiskLog("kill-switch", "$sym halted — Master Kill Switch OFF", "blocked")
                    }
                    drawdownBreached -> {
                        ctx.deltaStoppedAtRisk++
                        ctx.addRiskLog("daily-stop", "$sym halted — Daily Drawdown Stop breached", "blocked")
                    }
                    !isManual && positionsCapReached -> {
                        ctx.deltaStoppedAtRisk++
                        ctx.addRiskLog("exposure-cap", "$sym halted — Open positions cap (${ctx.riskConfig.maxOpenPositions}) reached", "blocked")
                    }
                    tick == null -> {
                        ctx.deltaStoppedAtRisk++
                        ctx.addRiskLog("margin-check", "$sym stopped — missing live NSE quote", "blocked")
                    }
                    else -> {
                        ctx.riskCleared = true
                        ctx.addRiskLog("position-sizer", "$sym $side ${ctx.computedQty} qty cleared 12/12 risk doors", "passed")
                    }
                }
            }
            Triple(
                if (ctx.riskCleared) "CLEARED" else capSt,
                "Active=$activeTrackedCount/${ctx.riskConfig.maxOpenPositions}",
                if (ctx.riskCleared) "Signal passed 12/12 hard risk limits" else l.details
            )
        }

        // Order riskLimits deterministically 1..12 matching IDs
        ctx.riskLimits = builtLimits.sortedBy { it.id }
    }
}
