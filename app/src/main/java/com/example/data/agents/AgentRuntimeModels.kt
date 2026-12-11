package com.example.data.agents

import com.example.broker.AccountFunds
import com.example.broker.BrokerOrderResult
import com.example.broker.BrokerPosition
import com.example.broker.HistoricalCandle
import com.example.broker.LiveTick
import com.example.broker.RateLimitTelemetry
import com.example.data.AgentLogEntry
import com.example.data.BacktestWorker
import com.example.data.PaperOrder
import com.example.data.RejectLogEntry
import com.example.data.RiskConfig
import com.example.data.RiskLimit
import com.example.data.RiskLogEntry
import com.example.data.ServiceHealthTile
import com.example.data.StrategySpec
import com.example.data.TradingIdea
import com.example.data.UnitTestCell
import com.example.data.ValidationGate
import com.example.data.WalkForwardResult
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class AgentExecutionResult(
    val agentId: Int,
    val agentName: String,
    val phaseIndex: Int,
    val status: String,
    val inputSummary: String,
    val outputSummary: String,
    val executionTimeUs: Long
)

data class SymbolIndicators(
    val symbol: String,
    val ltp: Double,
    val ema9: Double,
    val ema21: Double,
    val sma50: Double,
    val rsi14: Double,
    val atr14: Double,
    val volatilityPct: Double,
    val volumeRatio: Double,
    val niftyCorrelation: Double,
    val regime: String,
    val signalSide: String
)

data class WalkForwardSymbolStat(
    val symbol: String,
    val trainWinRate: Double,
    val testWinRate: Double,
    val trades: Int,
    val profitFactor: Double,
    val maxDrawdownPct: Double
)

/**
 * Shared synchronized pipeline bus passed sequentially through all 96 agents:
 * Phase 1 (13-24 Data) -> Phase 2 (25-36 Research) -> Phase 3 (37-48 Strategy) ->
 * Phase 4 (49-60 Backtest) -> Phase 5 (61-72 Validation) -> Phase 6 (73-84 Risk) ->
 * Phase 7 (85-96 Execution) -> Phase 0 (1-12 Monitoring & Watchdog).
 */
class AgentPipelineContext(
    val nowMs: Long,
    val timeStr: String,
    val session: String,
    val selectedSymbol: String,
    val rawTicks: Map<String, LiveTick>,
    val rawCandles: Map<String, List<HistoricalCandle>>,
    val riskConfig: RiskConfig,
    val killSwitchArmed: Boolean,
    val goLiveApproved: Boolean,
    val isBrokerAuthenticated: Boolean,
    val funds: AccountFunds,
    val livePositions: List<BrokerPosition>,
    val feedStatus: String,
    val feedLatencyMs: Long,
    val rateTelemetry: RateLimitTelemetry,
    val enabledGates: Set<String>,
    val manualOrderRequest: Pair<String, String>?,
    val liveOrderDispatcher: (suspend (String, String, Int, Double) -> BrokerOrderResult)?,
    val orderHistory: ArrayDeque<PaperOrder>,
    val rejectHistory: ArrayDeque<RejectLogEntry>,
    val riskHistory: ArrayDeque<RiskLogEntry>,
    val agentLogHistory: ArrayDeque<AgentLogEntry>,
    val gateRejectCounts: MutableMap<String, Int>,
    val lastSignalSideBySymbol: MutableMap<String, String>,
    val lastSignalTsBySymbol: MutableMap<String, Long>,
    val lastEvaluatedCandleTsBySymbol: MutableMap<String, Long>,
    val lastEvaluatedLtpBySymbol: MutableMap<String, Double>,
    val lastQuarantineTsBySymbol: MutableMap<String, Long>,
    val expectedSeries: MutableList<Float>,
    val paperSeries: MutableList<Float>,
    val nextOrderId: () -> String
) {
    // Synchronized downstream state passed across agent clusters
    val cleanedTicks = linkedMapOf<String, LiveTick>()
    val cleanedCandles = linkedMapOf<String, List<HistoricalCandle>>()
    val quarantinedSymbols = mutableListOf<String>()
    val spreadMapBps = mutableMapOf<String, Double>()
    val avgVolumeBySymbol = mutableMapOf<String, Double>()
    var gapCount: Int = 0
    var activeFeedRoute: String = "NSE PRIMARY"

    val indicatorsBySymbol = linkedMapOf<String, SymbolIndicators>()
    var rankedIdeas: List<TradingIdea> = emptyList()
    var focusedSymbol: String = selectedSymbol
    var focusedIdea: TradingIdea? = null

    var strategySpec: StrategySpec = StrategySpec(symbol = selectedSymbol, activeSession = session)
    var unitTests: List<UnitTestCell> = emptyList()
    var strategyVersionTag: String = "v2.4.0-nse"
    var codeReviewPassed: Boolean = false

    val backtestStatsBySymbol = linkedMapOf<String, WalkForwardSymbolStat>()
    var backtestWorkers: List<BacktestWorker> = emptyList()
    var walkForward: WalkForwardResult = WalkForwardResult()
    var estimatedCostBps: Double = 5.0
    var monteCarloP5DrawdownPct: Double = 0.0
    var totalBacktestSamples: Int = 0

    var candidateSymbol: String? = null
    var candidateSide: String? = null
    var validationGates: List<ValidationGate> = emptyList()
    var passedAllGates: Boolean = false
    var failedGateName: String? = null
    var failedReason: String = ""

    var riskLimits: List<RiskLimit> = emptyList()
    var drawdownBreached: Boolean = false
    var positionsCapReached: Boolean = false
    var riskCleared: Boolean = false
    var computedQty: Int = 0
    var computedStopDist: Double = 0.0
    var computedFillPrice: Double = 0.0
    var equityInr: Double = 100_000.0
    var currentPnlInr: Double = 0.0

    var routedOrder: PaperOrder? = null
    var executionLatencyMs: Long = feedLatencyMs

    var serviceHealth: List<ServiceHealthTile> = emptyList()
    var accuracyLevel: Double = 0.0
    var reviewVerdict: String = "INIT"

    // Persistent counters accumulated from AgentEngine state
    var deltaAgentRuns: Int = 0
    var deltaSignalsChecked: Int = 0
    var deltaRejectedValidation: Int = 0
    var deltaValidated: Int = 0
    var deltaStoppedAtRisk: Int = 0
    var deltaPassedToPaper: Int = 0
    var deltaErrorsCaught: Int = 0
    var deltaQuarantined: Int = 0

    val executions = linkedMapOf<Int, AgentExecutionResult>()

    inline fun runAgent(
        agentId: Int,
        agentName: String,
        phaseIndex: Int,
        crossinline block: () -> Triple<String, String, String> // (status, input, output)
    ) {
        val t0 = System.nanoTime()
        val (status, input, output) = block()
        val elapsedUs = max(1L, (System.nanoTime() - t0) / 1000L)
        deltaAgentRuns++
        executions[agentId] = AgentExecutionResult(
            agentId = agentId,
            agentName = agentName,
            phaseIndex = phaseIndex,
            status = status,
            inputSummary = input,
            outputSummary = output,
            executionTimeUs = elapsedUs
        )
    }

    fun addRejectLog(sym: String, gate: String, reason: String) {
        if (rejectHistory.size >= 20) rejectHistory.removeLast()
        rejectHistory.addFirst(RejectLogEntry(timeStr, sym, gate, reason))
    }

    fun addRiskLog(agent: String, msg: String, verdict: String) {
        if (riskHistory.size >= 20) riskHistory.removeLast()
        riskHistory.addFirst(RiskLogEntry(timeStr, agent, msg, verdict))
    }

    fun addPaperOrder(order: PaperOrder) {
        if (orderHistory.size >= 25) orderHistory.removeLast()
        orderHistory.addFirst(order)
    }

    fun addAgentLog(agent: String, msg: String, tag: String) {
        if (agentLogHistory.size >= 30) agentLogHistory.removeLast()
        agentLogHistory.addFirst(AgentLogEntry(timeStr, agent, msg, tag))
    }
}

internal object QuantMath {
    fun ema(prices: List<Double>, period: Int): Double {
        if (prices.isEmpty()) return 0.0
        val k = 2.0 / (period + 1)
        var ema = prices.first()
        for (i in 1 until prices.size) {
            ema = prices[i] * k + ema * (1.0 - k)
        }
        return ema
    }

    fun sma(prices: List<Double>, period: Int): Double {
        if (prices.isEmpty()) return 0.0
        return prices.takeLast(period).average()
    }

    fun rsi(prices: List<Double>, period: Int): Double {
        if (prices.size <= period) return 50.0
        var gains = 0.0
        var losses = 0.0
        for (i in (prices.size - period) until prices.size) {
            val diff = prices[i] - prices[i - 1]
            if (diff > 0) gains += diff else losses -= diff
        }
        if (losses == 0.0) return 100.0
        val rs = (gains / period) / (losses / period)
        return 100.0 - (100.0 / (1.0 + rs))
    }

    fun atr(candles: List<HistoricalCandle>, period: Int): Double {
        if (candles.size < 2) return 0.0
        val start = max(1, candles.size - period)
        var sum = 0.0
        for (i in start until candles.size) {
            val c = candles[i]
            val prevClose = candles[i - 1].close
            val tr = max(c.high - c.low, max(abs(c.high - prevClose), abs(c.low - prevClose)))
            sum += tr
        }
        return sum / max(1, candles.size - start)
    }

    fun pearsonCorr(xs: List<Double>, ys: List<Double>): Double {
        val n = minOf(xs.size, ys.size)
        if (n < 5) return 0.0
        val xSub = xs.takeLast(n)
        val ySub = ys.takeLast(n)
        val mx = xSub.average()
        val my = ySub.average()
        var num = 0.0
        var dx2 = 0.0
        var dy2 = 0.0
        for (i in 0 until n) {
            val dx = xSub[i] - mx
            val dy = ySub[i] - my
            num += dx * dy
            dx2 += dx * dx
            dy2 += dy * dy
        }
        val denom = kotlin.math.sqrt(dx2 * dy2)
        return if (denom > 1e-9) (num / denom).coerceIn(-1.0, 1.0) else 0.0
    }

    fun fmt(p: Double): String {
        return if (p < 10.0) String.format(Locale.US, "%.4f", p)
        else String.format(Locale.US, "%.2f", p)
    }
}
