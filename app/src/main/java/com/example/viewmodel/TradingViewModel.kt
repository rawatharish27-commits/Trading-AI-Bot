package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.broker.BrokerCredentials
import com.example.data.AgentGroup
import com.example.data.AgentInspection
import com.example.data.RiskConfig
import com.example.service.TradingBackgroundService
import com.example.service.TradingEngineHost
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "TradingViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted", "quota", "rate limit", "too many requests"
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

class TradingViewModel(application: Application) : AndroidViewModel(application) {

    private val host = TradingEngineHost.get(application)

    val agentGroups: List<AgentGroup> = host.agentGroups

    val connectionStatus = host.connectionStatus
    val brokerProfile = host.brokerProfile
    val brokerFunds = host.brokerFunds
    val brokerPositions = host.brokerPositions
    val liveTicks = host.liveTicks
    val savedCredentials = host.savedCredentials
    val feedStatus = host.feedStatus
    val feedLatencyMs = host.feedLatencyMs
    val rateTelemetry = host.rateTelemetry

    val selectedSymbol = host.selectedSymbol
    val isArmed = host.isArmed
    val goLiveApproved = host.goLiveApproved
    val riskConfig = host.riskConfig
    val enabledGates = host.enabledGates
    val pipelineSnapshot = host.pipelineSnapshot
    val isCycleRunning = host.isCycleRunning
    val isBackgroundServiceRunning = host.isBackgroundServiceRunning

    private val _inspectedNode = MutableStateFlow<AgentInspection?>(null)
    val inspectedNode: StateFlow<AgentInspection?> = _inspectedNode.asStateFlow()

    private val _aiUiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiUiState: StateFlow<AiUiState> = _aiUiState.asStateFlow()

    fun selectSymbol(symbol: String) = host.selectSymbol(symbol)

    fun forceRunCycle() = host.forceRunCycle()

    fun syncAccountNow() = host.syncAccountNow()

    fun placeManualStrategyOrder(symbol: String, side: String) = host.placeManualStrategyOrder(symbol, side)

    fun startBackgroundEngine() {
        TradingBackgroundService.start(getApplication())
    }

    fun stopBackgroundEngine() {
        TradingBackgroundService.stop(getApplication())
    }

    fun inspectAgentNode(phaseIndex: Int, agentIndex: Int) {
        _inspectedNode.value = host.inspectAgent(phaseIndex, agentIndex)
    }

    fun inspectCustomNode(
        agentId: Int,
        agentName: String,
        phaseName: String,
        roleDescription: String,
        liveInput: String,
        liveOutput: String,
        status: String,
        targetTabPhase: Int
    ) {
        _inspectedNode.value = AgentInspection(
            agentId = agentId,
            agentName = agentName,
            phaseName = phaseName,
            roleDescription = roleDescription,
            liveInput = liveInput,
            liveOutput = liveOutput,
            status = status,
            targetTabPhase = targetTabPhase
        )
    }

    fun dismissInspector() {
        _inspectedNode.value = null
    }

    fun connectBroker(credentials: BrokerCredentials) {
        viewModelScope.launch {
            host.connectBroker(credentials)
        }
    }

    fun disconnectBroker() = host.disconnectBroker()

    fun toggleKillSwitch() = host.toggleKillSwitch()

    fun toggleGoLive() = host.toggleGoLive()

    fun updateRiskConfig(newConfig: RiskConfig) = host.updateRiskConfig(newConfig)

    fun toggleValidationGate(gateName: String) = host.toggleValidationGate(gateName)

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun askAiAssistant(question: String) {
        viewModelScope.launch {
            _aiUiState.value = AiUiState.Loading
            try {
                val snap = pipelineSnapshot.value
                val livePricesSummary = liveTicks.value.values.joinToString("; ") {
                    val spreadNote = if (it.isSyntheticSpread) "LTP-only" else "${String.format("%.1f", it.spreadBps)}bps"
                    "${it.displaySymbol}=₹${String.format("%.2f", it.ltp)} (${String.format("%.2f", it.changePercent)}%, $spreadNote)"
                }.ifBlank { "Connecting NSE feeds" }
                val topIdea = snap.rankedIdeas.firstOrNull()
                val recentLogs = snap.agentLogs.take(5).joinToString(" | ") { "${it.agentName}: ${it.message}" }
                val bucketSummary = rateTelemetry.value.buckets.joinToString(", ") {
                    "${it.label}=${it.available}/${it.capacity} (served ${it.requestsServed})"
                }
                val posSummary = brokerPositions.value.take(5).joinToString(", ") {
                    "${it.tradingSymbol} qty=${it.netQty} pnl=₹${String.format("%.2f", it.pnl)}"
                }.ifBlank { "None" }

                val contextPrompt = """
                    You are the Chief NSE Quantitative Strategist of this 96-agent algorithmic trading system connected to NSE India & Angel One SmartAPI.
                    LIVE NSE TELEMETRY (${snap.currentSession}):
                    - Focused NSE Symbol: ${snap.activeSymbol}
                    - Broker Connection: ${connectionStatus.value} (Equity ₹${String.format("%.2f", brokerFunds.value.netEquity)}, Open Positions: $posSummary)
                    - Background Sync Engine: ${if (isBackgroundServiceRunning.value) "24/7 ACTIVE" else "Foreground UI"}
                    - Rate Limiter Buckets: $bucketSummary (429 backoffs=${rateTelemetry.value.backoffEvents})
                    - System Accuracy Level: ${snap.stats.accuracyLevel}% | Walk-Forward OOS Win=${String.format("%.1f", snap.walkForward.testWinRate)}% | PF=${String.format("%.2f", snap.walkForward.profitFactor)}
                    - Active Feed: ${feedStatus.value} (${feedLatencyMs.value}ms)
                    - Live NSE Quotes: $livePricesSummary
                    - Strategy Rules: ${topIdea?.title ?: "Scanning"} (Evidence ${topIdea?.evidenceScore ?: 0}%, EMA9=${snap.strategySpec.emaFast}, EMA21=${snap.strategySpec.emaSlow}, RSI=${snap.strategySpec.rsiValue}, ATR=${snap.strategySpec.atrValue})
                    - Validation Funnel: Suggested=${snap.stats.funnelSuggested}, Rejected=${snap.stats.funnelRejected}, Validated=${snap.stats.funnelValidated}
                    - Risk Guardrails: Armed=${isArmed.value}, Risk/Trade=${riskConfig.value.riskPerTradePct}%, StoppedAtRing=${snap.stats.stoppedAtRiskRing}, Orders=${snap.stats.paperOrders}, PaperPnL=₹${String.format("%.2f", snap.stats.totalPaperPnlInr)}
                    - Recent Agent Logs: $recentLogs

                    User Question: $question
                    Provide a concise, sharp quantitative analysis referencing the live NSE numbers and INR risk metrics above. Avoid excessive raw markdown symbols.
                """.trimIndent()

                val fullText = runWithFallback { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(contextPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            _aiUiState.value = AiUiState.Streaming(buffer.toString())
                        }
                    }
                    buffer.toString()
                }
                if (fullText.isNotBlank()) {
                    _aiUiState.value = AiUiState.Success(fullText)
                } else {
                    _aiUiState.value = AiUiState.Error("AI returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI request timed out", e)
                _aiUiState.value = AiUiState.Error("AI request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI generation failed", e)
                _aiUiState.value = AiUiState.Error(e.localizedMessage ?: "AI generation failed.")
            }
        }
    }
}
