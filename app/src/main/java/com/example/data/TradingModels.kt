package com.example.data

import com.example.broker.HistoricalCandle

data class AgentGroup(
    val id: Int,
    val name: String,
    val phase: String,
    val agentCount: Int,
    val status: String,
    val description: String,
    val agentNames: List<String>
)

data class AgentInspection(
    val agentId: Int,
    val agentName: String,
    val phaseName: String,
    val roleDescription: String,
    val liveInput: String,
    val liveOutput: String,
    val status: String,
    val targetTabPhase: Int
)

data class TradingIdea(
    val rank: Int,
    val title: String,
    val symbol: String,
    val timeframe: String,
    val evidenceScore: Int,
    val status: String,
    val description: String,
    val winRate: Double,
    val sampleTrades: Int,
    val signalSide: String,
    val currentLtp: Double = 0.0
)

data class StrategySpec(
    val ideaTitle: String = "Scanning NSE Market...",
    val symbol: String = "NIFTY 50",
    val ifCondition: String = "Fetching live NSE 15m candles",
    val andCondition: String = "Evaluating EMA(9/21), RSI(14) & spread",
    val thenAction: String = "Signal LONG or SHORT",
    val exitRule: String = "1.9x ATR Stop / 2.8x ATR Target / NSE 15:15 IST",
    val rangeBars: Int = 12,
    val atrMult: Double = 1.9,
    val activeSession: String = "NSE IST",
    val rsiValue: Double = 50.0,
    val emaFast: Double = 0.0,
    val emaSlow: Double = 0.0,
    val atrValue: Double = 0.0,
    val sma50: Double = 0.0
)

data class UnitTestCell(
    val index: Int,
    val name: String,
    val passed: Boolean,
    val warning: Boolean = false
)

data class BacktestWorker(
    val id: Int,
    val symbol: String,
    val status: String,
    val progress: Float,
    val winRate: Double,
    val trades: Int
)

data class WalkForwardResult(
    val runsPassed: Int = 0,
    val runsFailed: Int = 0,
    val trainWinRate: Double = 0.0,
    val testWinRate: Double = 0.0,
    val profitFactor: Double = 0.0,
    val overfitFlags: List<String> = emptyList()
)

data class ValidationGate(
    val id: Int,
    val name: String,
    val description: String,
    val enabled: Boolean,
    val passedLast: Boolean,
    val rejectionCount: Int,
    val lastReason: String = "OK"
)

data class RejectLogEntry(
    val timestamp: String,
    val symbol: String,
    val gateName: String,
    val reason: String
)

data class RiskConfig(
    val riskPerTradePct: Double = 1.0,
    val dailyDrawdownStopPct: Double = 3.5,
    val maxOpenPositions: Int = 3,
    val maxSpreadBps: Double = 20.0,
    val maxLeverage: Int = 5
)

data class RiskLimit(
    val id: Int,
    val name: String,
    val limitType: String,
    val status: String,
    val details: String
)

data class RiskLogEntry(
    val timestamp: String,
    val agentName: String,
    val message: String,
    val verdict: String
)

data class PaperOrder(
    val orderId: String,
    val symbol: String,
    val action: String,
    val lots: String,
    val qty: Int = 1,
    val entryPrice: Double,
    val currentLtp: Double = entryPrice,
    val pnlInr: Double = 0.0,
    val status: String,
    val timestamp: String,
    val note: String,
    val latencyMs: Long,
    val isLiveBrokerOrder: Boolean = false
)

data class AgentLogEntry(
    val timestamp: String,
    val agentName: String,
    val message: String,
    val tag: String
)

data class ServiceHealthTile(
    val name: String,
    val healthy: Boolean,
    val detail: String
)

data class SystemStats(
    val agentRuns: Int = 0,
    val signalsChecked: Int = 0,
    val rejectedByRules: Int = 0,
    val paperOrders: Int = 0,
    val errorsCaught: Int = 0,
    val waitingForYourYes: Int = 0,
    val funnelSuggested: Int = 0,
    val funnelRejected: Int = 0,
    val funnelValidated: Int = 0,
    val stoppedAtRiskRing: Int = 0,
    val passedToPaper: Int = 0,
    val quarantinedTicks: Int = 0,
    val candleGaps: Int = 0,
    val serviceHealthCount: Int = 0,
    val serviceHealthTotal: Int = 12,
    val accuracyLevel: Double = 0.0,
    val totalPaperPnlInr: Double = 0.0,
    val expectedDriftSeries: List<Float> = emptyList(),
    val paperDriftSeries: List<Float> = emptyList()
)

data class PipelineSnapshot(
    val stats: SystemStats = SystemStats(),
    val rankedIdeas: List<TradingIdea> = emptyList(),
    val strategySpec: StrategySpec = StrategySpec(),
    val unitTests: List<UnitTestCell> = emptyList(),
    val backtestWorkers: List<BacktestWorker> = emptyList(),
    val walkForward: WalkForwardResult = WalkForwardResult(),
    val validationGates: List<ValidationGate> = emptyList(),
    val rejectLogs: List<RejectLogEntry> = emptyList(),
    val riskLimits: List<RiskLimit> = emptyList(),
    val riskLogs: List<RiskLogEntry> = emptyList(),
    val paperOrders: List<PaperOrder> = emptyList(),
    val agentLogs: List<AgentLogEntry> = emptyList(),
    val serviceHealth: List<ServiceHealthTile> = emptyList(),
    val activeCandles: List<HistoricalCandle> = emptyList(),
    val activeSymbol: String = "NIFTY 50",
    val currentSession: String = "NSE IST"
)
