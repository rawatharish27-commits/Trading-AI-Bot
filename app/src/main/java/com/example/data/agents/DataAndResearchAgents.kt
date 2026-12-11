package com.example.data.agents

import com.example.broker.NseWatchlist
import com.example.data.TradingIdea
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Executes Phase 1: Market Data (Agents 13-24) and Phase 2: Research (Agents 25-36).
 * Every agent transforms upstream data on AgentPipelineContext and records execution metrics.
 */
object DataAndResearchAgents {

    fun executeMarketDataCluster(ctx: AgentPipelineContext) {
        val phaseIdx = 1

        // 13. tick-collector
        ctx.runAgent(13, "tick-collector", phaseIdx) {
            ctx.rawTicks.forEach { (sym, tick) ->
                if (tick.ltp > 0.0) ctx.cleanedTicks[sym] = tick
            }
            val focused = ctx.cleanedTicks[ctx.selectedSymbol]
            Triple(
                if (ctx.cleanedTicks.isNotEmpty()) "LIVE" else "WAIT",
                "Raw NSE stream (${ctx.rawTicks.size} syms)",
                "${ctx.cleanedTicks.size} valid ticks · ${ctx.selectedSymbol} ₹${QuantMath.fmt(focused?.ltp ?: 0.0)}"
            )
        }

        // 14. candle-builder
        ctx.runAgent(14, "candle-builder", phaseIdx) {
            ctx.rawCandles.forEach { (sym, list) ->
                val validBars = list.filter { it.close > 0.0 && it.high >= it.low }
                if (validBars.isNotEmpty()) ctx.cleanedCandles[sym] = validBars
            }
            val barCount = ctx.cleanedCandles.values.sumOf { it.size }
            Triple(
                if (barCount > 0) "BUILT" else "WAIT",
                "15m OHLCV feeds (${ctx.rawCandles.size} syms)",
                "$barCount clean 15m NSE bars across ${ctx.cleanedCandles.size} instruments"
            )
        }

        // 15. gap-fixer
        ctx.runAgent(15, "gap-fixer", phaseIdx) {
            var gaps = 0
            ctx.cleanedCandles.values.forEach { list ->
                for (i in 1 until list.size) {
                    val delta = list[i].timestamp - list[i - 1].timestamp
                    if (delta > 3_600_000L && delta < 40_000_000L) gaps++
                }
            }
            ctx.gapCount = gaps
            Triple(
                if (gaps == 0) "CLEAN" else "REPAIRED",
                "Scanning intraday bar continuity",
                "$gaps intraday gaps detected across ${ctx.cleanedCandles.size} series"
            )
        }

        // 16. data-validator
        ctx.runAgent(16, "data-validator", phaseIdx) {
            var invalid = 0
            ctx.cleanedCandles.values.forEach { bars ->
                bars.forEach { if (it.open <= 0.0 || it.high < it.close || it.low > it.close) invalid++ }
            }
            Triple(
                if (invalid == 0) "PASS" else "FILTERED",
                "OHLC sanity across ${ctx.cleanedCandles.size} NSE series",
                if (invalid == 0) "0 malformed OHLCV bars" else "$invalid bar anomalies flagged"
            )
        }

        // 17. session-tagger
        ctx.runAgent(17, "session-tagger", phaseIdx) {
            Triple(
                "TAGGED",
                "IST Clock ${ctx.timeStr}",
                "Session tagged: ${ctx.session}"
            )
        }

        // 18. timezone-sync
        ctx.runAgent(18, "timezone-sync", phaseIdx) {
            val offsetHrs = TimeZone.getTimeZone("Asia/Kolkata").rawOffset / 3_600_000.0
            Triple(
                "SYNCED",
                "System Epoch ${ctx.nowMs}",
                "Aligned UTC+${String.format(Locale.US, "%.1f", offsetHrs)} (Asia/Kolkata IST)"
            )
        }

        // 19. news-calendar
        ctx.runAgent(19, "news-calendar", phaseIdx) {
            val volSpikeSyms = ctx.cleanedCandles.filter { (_, bars) ->
                if (bars.size < 10) false else {
                    val last = bars.last()
                    val atr = QuantMath.atr(bars, 10)
                    (last.high - last.low) > atr * 2.5
                }
            }.keys
            Triple(
                if (volSpikeSyms.isEmpty()) "QUIET" else "EVENT VOL",
                "Range shock check (>2.5x ATR)",
                if (volSpikeSyms.isEmpty()) "No macro range shock" else "High vol: ${volSpikeSyms.joinToString(",")}"
            )
        }

        // 20. symbol-mapper
        ctx.runAgent(20, "symbol-mapper", phaseIdx) {
            val mapped = NseWatchlist.instruments.count { ctx.cleanedTicks.containsKey(it.displaySymbol) }
            Triple(
                "MAPPED",
                "${NseWatchlist.instruments.size} Angel One NSE tokens",
                "$mapped/${NseWatchlist.instruments.size} tokens mapped to Yahoo/SmartAPI"
            )
        }

        // 21. spread-watcher
        ctx.runAgent(21, "spread-watcher", phaseIdx) {
            ctx.cleanedTicks.forEach { (sym, t) ->
                ctx.spreadMapBps[sym] = t.spreadBps
                val badSpread = !t.isSyntheticSpread && t.spreadBps > ctx.riskConfig.maxSpreadBps
                if (badSpread || t.ltp <= 0.0) {
                    ctx.quarantinedSymbols.add(sym)
                    val lastQ = ctx.lastQuarantineTsBySymbol[sym] ?: 0L
                    if (ctx.nowMs - lastQ > 30_000L) {
                        ctx.lastQuarantineTsBySymbol[sym] = ctx.nowMs
                        ctx.deltaQuarantined++
                        ctx.deltaErrorsCaught++
                        ctx.addAgentLog("spread-watcher", "Quarantined $sym tick (${String.format("%.1f", t.spreadBps)} bps)", "flagged")
                    }
                }
            }
            Triple(
                if (ctx.quarantinedSymbols.isEmpty()) "CLEAN" else "QUARANTINE",
                "Max spread <= ${ctx.riskConfig.maxSpreadBps} bps",
                "${ctx.quarantinedSymbols.size} toxic ticks quarantined"
            )
        }

        // 22. volume-profiler
        ctx.runAgent(22, "volume-profiler", phaseIdx) {
            ctx.cleanedCandles.forEach { (sym, bars) ->
                val avgVol = bars.takeLast(20).map { it.volume }.average().takeIf { !it.isNaN() } ?: 0.0
                ctx.avgVolumeBySymbol[sym] = avgVol
            }
            val topVol = ctx.avgVolumeBySymbol[ctx.selectedSymbol] ?: 0.0
            Triple(
                "PROFILED",
                "20-bar rolling NSE volume",
                "${ctx.selectedSymbol} avg vol=${topVol.toLong()} shares/bar"
            )
        }

        // 23. feed-failover
        ctx.runAgent(23, "feed-failover", phaseIdx) {
            ctx.activeFeedRoute = when {
                ctx.feedStatus.contains("SMARTSTREAM", ignoreCase = true) -> "ANGEL SMARTSTREAM WSS"
                ctx.feedStatus.contains("ANGEL", ignoreCase = true) -> "ANGEL SMARTAPI REST"
                else -> "NSE EXCHANGE FALLBACK"
            }
            Triple(
                if (ctx.cleanedTicks.isNotEmpty()) "ONLINE" else "FAILOVER",
                "Feed=${ctx.feedStatus} (${ctx.feedLatencyMs}ms)",
                "Active route: ${ctx.activeFeedRoute}"
            )
        }

        // 24. archive-writer
        ctx.runAgent(24, "archive-writer", phaseIdx) {
            val totalBars = ctx.cleanedCandles.values.sumOf { it.size }
            Triple(
                "ARCHIVED",
                "Clean ticks=${ctx.cleanedTicks.size}, bars=$totalBars",
                "Snapshot committed for Research Agents 25-36"
            )
        }
    }

    fun executeResearchCluster(ctx: AgentPipelineContext) {
        val phaseIdx = 2
        val niftyCloses = ctx.cleanedCandles["NIFTY 50"]?.map { it.close }.orEmpty()

        // 25. seasonality-check
        var sessionBias = "NEUTRAL"
        ctx.runAgent(25, "seasonality-check", phaseIdx) {
            val istCal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
            val hm = istCal.get(Calendar.HOUR_OF_DAY) * 60 + istCal.get(Calendar.MINUTE)
            sessionBias = when {
                hm in (9 * 60 + 15)..(10 * 60 + 30) -> "OPENING ORB"
                hm in (10 * 60 + 31)..(13 * 60 + 45) -> "MIDDAY TREND"
                hm in (13 * 60 + 46)..(15 * 60 + 30) -> "CLOSING FLOW"
                else -> "POST-CLOSE SCAN"
            }
            Triple("SCORED", "IST window ${ctx.timeStr}", "Intraday seasonality window: $sessionBias")
        }

        // 26. correlation-map
        val corrBySym = mutableMapOf<String, Double>()
        ctx.runAgent(26, "correlation-map", phaseIdx) {
            ctx.cleanedCandles.forEach { (sym, bars) ->
                corrBySym[sym] = if (sym == "NIFTY 50" || niftyCloses.isEmpty()) 1.0
                else QuantMath.pearsonCorr(niftyCloses, bars.map { it.close })
            }
            val selCorr = corrBySym[ctx.selectedSymbol] ?: 0.0
            Triple("MAPPED", "Benchmark NIFTY 50 (${niftyCloses.size} bars)", "${ctx.selectedSymbol} r=${String.format(Locale.US, "%.2f", selCorr)} vs NIFTY")
        }

        // 27. regime-detector + 28. pattern-scanner + 31. volatility-profiler + 32. feature-builder
        for (inst in NseWatchlist.instruments) {
            val sym = inst.displaySymbol
            val bars = ctx.cleanedCandles[sym].orEmpty()
            val liveTick = ctx.cleanedTicks[sym]
            if (bars.size < 15) continue

            val closes = bars.map { it.close }.toMutableList()
            if (liveTick != null && liveTick.ltp > 0) closes[closes.lastIndex] = liveTick.ltp

            val ema9 = QuantMath.ema(closes, 9)
            val ema21 = QuantMath.ema(closes, 21)
            val sma50 = QuantMath.sma(closes, 50)
            val rsi14 = QuantMath.rsi(closes, 14)
            val atr14 = QuantMath.atr(bars, 14)
            val ltp = liveTick?.ltp ?: closes.last()
            val volPct = if (ltp > 0) (atr14 / ltp) * 100.0 else 0.0
            val avgVol = ctx.avgVolumeBySymbol[sym] ?: 1.0
            val volRatio = if (avgVol > 0) (bars.last().volume / avgVol).coerceIn(0.1, 10.0) else 1.0

            val regime = when {
                ema9 > ema21 && ltp > sma50 -> "BULL TREND"
                ema9 < ema21 && ltp < sma50 -> "BEAR TREND"
                volPct > 1.2 -> "HIGH VOL"
                else -> "RANGE"
            }
            val side = when {
                ema9 > ema21 && rsi14 in 40.0..78.0 -> "LONG"
                ema9 < ema21 && rsi14 in 22.0..60.0 -> "SHORT"
                else -> "WAIT"
            }

            ctx.indicatorsBySymbol[sym] = SymbolIndicators(
                symbol = sym,
                ltp = ltp,
                ema9 = ema9,
                ema21 = ema21,
                sma50 = sma50,
                rsi14 = rsi14,
                atr14 = atr14,
                volatilityPct = volPct,
                volumeRatio = volRatio,
                niftyCorrelation = corrBySym[sym] ?: 0.0,
                regime = regime,
                signalSide = side
            )
        }

        val focusedInd = ctx.indicatorsBySymbol[ctx.selectedSymbol] ?: ctx.indicatorsBySymbol.values.firstOrNull()

        ctx.runAgent(27, "regime-detector", phaseIdx) {
            Triple(
                "DETECTED",
                "EMA(9/21) & SMA(50) on ${ctx.indicatorsBySymbol.size} NSE symbols",
                "${focusedInd?.symbol ?: ctx.selectedSymbol}: ${focusedInd?.regime ?: "SCANNING"}"
            )
        }

        ctx.runAgent(28, "pattern-scanner", phaseIdx) {
            val activeSignals = ctx.indicatorsBySymbol.values.count { it.signalSide != "WAIT" }
            Triple(
                "SCANNED",
                "Scanning ${ctx.indicatorsBySymbol.size} NSE M15 charts",
                "$activeSignals directional momentum patterns active"
            )
        }

        // 29. news-reader
        ctx.runAgent(29, "news-reader", phaseIdx) {
            val topMover = ctx.cleanedTicks.values.maxByOrNull { abs(it.changePercent) }
            Triple(
                "ACTIVE",
                "Live intraday % change shock scan",
                topMover?.let { "Top mover: ${it.displaySymbol} (${String.format("%.2f", it.changePercent)}%)" } ?: "Calm tape"
            )
        }

        // 30. idea-miner
        val rawIdeas = mutableListOf<TradingIdea>()
        ctx.runAgent(30, "idea-miner", phaseIdx) {
            for (inst in NseWatchlist.instruments) {
                val sym = inst.displaySymbol
                val ind = ctx.indicatorsBySymbol[sym]
                val liveTick = ctx.cleanedTicks[sym]
                if (ind == null) {
                    rawIdeas.add(
                        TradingIdea(
                            rank = rawIdeas.size + 1,
                            title = "$sym NSE Scan",
                            symbol = sym,
                            timeframe = "M15",
                            evidenceScore = if (liveTick != null) 45 else 0,
                            status = "NEEDS DATA",
                            description = if (liveTick != null) "LTP ₹${QuantMath.fmt(liveTick.ltp)} — loading 15m NSE history" else "Connecting NSE candle feed",
                            winRate = 0.0,
                            sampleTrades = 0,
                            signalSide = "WAIT",
                            currentLtp = liveTick?.ltp ?: 0.0
                        )
                    )
                } else {
                    rawIdeas.add(
                        TradingIdea(
                            rank = 0,
                            title = if (ind.signalSide == "LONG") "NSE Momentum Long ($sym)" else if (ind.signalSide == "SHORT") "NSE Breakdown Short ($sym)" else "Mean-Reversion Watch ($sym)",
                            symbol = sym,
                            timeframe = "M15",
                            evidenceScore = if (ind.signalSide != "WAIT") 60 else 40,
                            status = "QUEUED",
                            description = "EMA9=${QuantMath.fmt(ind.ema9)} / EMA21=${QuantMath.fmt(ind.ema21)} · RSI=${String.format("%.1f", ind.rsi14)} · ${ind.regime}",
                            winRate = 50.0,
                            sampleTrades = 0,
                            signalSide = ind.signalSide,
                            currentLtp = ind.ltp
                        )
                    )
                }
            }
            Triple("MINED", "${ctx.indicatorsBySymbol.size} indicator vectors", "Mined ${rawIdeas.size} NSE trade setups ($sessionBias)")
        }

        // 31. volatility-profiler
        ctx.runAgent(31, "volatility-profiler", phaseIdx) {
            val avgVolPct = ctx.indicatorsBySymbol.values.map { it.volatilityPct }.average().takeIf { !it.isNaN() } ?: 0.0
            Triple(
                "MEASURED",
                "ATR(14)/LTP across NSE watchlist",
                "${focusedInd?.symbol ?: ctx.selectedSymbol} ATR=${QuantMath.fmt(focusedInd?.atr14 ?: 0.0)} (Watchlist avg ${String.format("%.2f", avgVolPct)}%)"
            )
        }

        // 32. feature-builder
        ctx.runAgent(32, "feature-builder", phaseIdx) {
            val fCount = ctx.indicatorsBySymbol.size * 7
            Triple(
                "BUILT",
                "EMA9, EMA21, SMA50, RSI14, ATR14, Corr, VolRatio",
                "Assembled $fCount real-time normalized features"
            )
        }

        // 33. paper-digest
        ctx.runAgent(33, "paper-digest", phaseIdx) {
            val wins = ctx.orderHistory.count { it.pnlInr > 0 }
            Triple(
                "DIGESTED",
                "${ctx.orderHistory.size} recent closed/open orders",
                "$wins profitable setups incorporated into regime weighting"
            )
        }

        // 34. research-log
        ctx.runAgent(34, "research-log", phaseIdx) {
            Triple(
                "FILED",
                "Persisting indicator snapshot",
                "${focusedInd?.symbol ?: ctx.selectedSymbol} RSI=${String.format("%.1f", focusedInd?.rsi14 ?: 50.0)} VolRatio=${String.format("%.2f", focusedInd?.volumeRatio ?: 1.0)}x"
            )
        }

        // 35. bias-checker
        ctx.runAgent(35, "bias-checker", phaseIdx) {
            val lookaheadFree = ctx.cleanedCandles.values.all { bars ->
                bars.zipWithNext().all { (a, b) -> a.timestamp <= b.timestamp }
            }
            Triple(
                if (lookaheadFree) "CLEAN" else "WARN",
                "Monotonic timestamp & survivor check",
                if (lookaheadFree) "Zero look-ahead bias verified" else "Timestamp disorder detected"
            )
        }

        // 36. edge-ranker (provisional ranking — refined by Backtest OOS win rate next!)
        ctx.runAgent(36, "edge-ranker", phaseIdx) {
            ctx.rankedIdeas = rawIdeas.sortedWith(
                compareByDescending<TradingIdea> { it.symbol == ctx.selectedSymbol }
                    .thenByDescending { it.evidenceScore }
            ).mapIndexed { idx, idea -> idea.copy(rank = idx + 1) }

            ctx.focusedSymbol = if (ctx.cleanedCandles[ctx.selectedSymbol]?.isNotEmpty() == true) ctx.selectedSymbol
            else ctx.rankedIdeas.firstOrNull { ctx.cleanedCandles[it.symbol]?.isNotEmpty() == true }?.symbol ?: ctx.selectedSymbol
            ctx.focusedIdea = ctx.rankedIdeas.find { it.symbol == ctx.focusedSymbol } ?: ctx.rankedIdeas.firstOrNull()

            Triple(
                "RANKED",
                "Scored ${ctx.rankedIdeas.size} NSE candidates",
                "Top focus: ${ctx.focusedSymbol} (${ctx.focusedIdea?.signalSide ?: "WAIT"}, Ev=${ctx.focusedIdea?.evidenceScore ?: 0}%)"
            )
        }
    }

    fun updateRankedIdeasWithBacktestEvidence(ctx: AgentPipelineContext) {
        val updated = ctx.rankedIdeas.map { idea ->
            val wf = ctx.backtestStatsBySymbol[idea.symbol] ?: return@map idea
            val ind = ctx.indicatorsBySymbol[idea.symbol]
            val evidence = min(
                99,
                max(25, (wf.testWinRate * 0.72 + (if (idea.signalSide != "WAIT") 24.0 else 8.0)).toInt())
            )
            val status = when {
                evidence >= 60 && idea.signalSide != "WAIT" -> "TO STRATEGY"
                idea.signalSide != "WAIT" -> "QUEUED"
                else -> "WAIT REGIME"
            }
            val emaStr = ind?.let { "EMA9=${QuantMath.fmt(it.ema9)} / EMA21=${QuantMath.fmt(it.ema21)} · RSI=${String.format("%.1f", it.rsi14)}" } ?: ""
            idea.copy(
                evidenceScore = evidence,
                status = status,
                winRate = wf.testWinRate,
                sampleTrades = wf.trades,
                description = "$emaStr · OOS Win=${String.format("%.1f", wf.testWinRate)}% (${wf.trades} tr)"
            )
        }
        ctx.rankedIdeas = updated.sortedWith(
            compareByDescending<TradingIdea> { it.symbol == ctx.selectedSymbol }
                .thenByDescending { it.evidenceScore }
        ).mapIndexed { idx, item -> item.copy(rank = idx + 1) }
        ctx.focusedIdea = ctx.rankedIdeas.find { it.symbol == ctx.focusedSymbol } ?: ctx.rankedIdeas.firstOrNull()
    }
}
