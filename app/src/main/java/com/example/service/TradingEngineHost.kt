package com.example.service

import android.content.Context
import com.example.broker.AccountFunds
import com.example.broker.BrokerCredentials
import com.example.broker.BrokerPosition
import com.example.broker.BrokerProfile
import com.example.broker.LiveBrokerRepository
import com.example.broker.LiveTick
import com.example.broker.RateLimitTelemetry
import com.example.data.AgentEngine
import com.example.data.AgentGroup
import com.example.data.AgentInspection
import com.example.data.PipelineSnapshot
import com.example.data.RiskConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-wide singleton hosting the Angel One SmartAPI repository, NSE market feeds,
 * and the 96-Agent Quant Engine so processing continues seamlessly across screen rotations
 * and when the Android Foreground Service keeps trading sync alive in the background.
 */
class TradingEngineHost private constructor(context: Context) {
    private val appContext = context.applicationContext
    val brokerRepository = LiveBrokerRepository(appContext)
    val agentEngine = AgentEngine()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cycleMutex = Mutex()
    private var engineLoopJob: Job? = null

    val agentGroups: List<AgentGroup> = agentEngine.agentGroups

    val connectionStatus: StateFlow<String> = brokerRepository.connectionStatus
    val brokerProfile: StateFlow<BrokerProfile> = brokerRepository.profile
    val brokerFunds: StateFlow<AccountFunds> = brokerRepository.funds
    val brokerPositions: StateFlow<List<BrokerPosition>> = brokerRepository.positions
    val liveTicks: StateFlow<Map<String, LiveTick>> = brokerRepository.liveTicks
    val savedCredentials: StateFlow<BrokerCredentials> = brokerRepository.savedCredentials
    val feedStatus: StateFlow<String> = brokerRepository.marketFeedClient.feedStatus
    val feedLatencyMs: StateFlow<Long> = brokerRepository.marketFeedClient.feedLatencyMs
    val rateTelemetry: StateFlow<RateLimitTelemetry> = brokerRepository.rateLimiter.telemetry

    private val _selectedSymbol = MutableStateFlow("NIFTY 50")
    val selectedSymbol: StateFlow<String> = _selectedSymbol.asStateFlow()

    private val _isArmed = MutableStateFlow(true)
    val isArmed: StateFlow<Boolean> = _isArmed.asStateFlow()

    private val _goLiveApproved = MutableStateFlow(false)
    val goLiveApproved: StateFlow<Boolean> = _goLiveApproved.asStateFlow()

    private val _riskConfig = MutableStateFlow(RiskConfig())
    val riskConfig: StateFlow<RiskConfig> = _riskConfig.asStateFlow()

    private val _enabledGates = MutableStateFlow(
        setOf(
            "signal-checker", "data-freshness", "duplicate-guard", "session-gate",
            "news-gate", "spread-gate", "schema-check", "sanity-bounds",
            "conflict-resolver", "replay-tester", "explain-agent", "reject-logger"
        )
    )
    val enabledGates: StateFlow<Set<String>> = _enabledGates.asStateFlow()

    private val _pipelineSnapshot = MutableStateFlow(PipelineSnapshot())
    val pipelineSnapshot: StateFlow<PipelineSnapshot> = _pipelineSnapshot.asStateFlow()

    private val _isCycleRunning = MutableStateFlow(false)
    val isCycleRunning: StateFlow<Boolean> = _isCycleRunning.asStateFlow()

    private val _isBackgroundServiceRunning = MutableStateFlow(false)
    val isBackgroundServiceRunning: StateFlow<Boolean> = _isBackgroundServiceRunning.asStateFlow()

    init {
        startEngineLoop()
    }

    private fun startEngineLoop() {
        if (engineLoopJob?.isActive == true) return
        engineLoopJob = scope.launch {
            var tickCycle = 0
            while (isActive) {
                if (tickCycle > 0 && tickCycle % 6 == 0 && brokerRepository.profile.value.isAuthenticated) {
                    runCatching { brokerRepository.refreshAccountAndMarket() }
                }
                runEngineCycle()
                tickCycle++
                delay(2500L)
            }
        }
    }

    suspend fun runEngineCycle(manualOrderRequest: Pair<String, String>? = null) {
        cycleMutex.withLock {
            val snapshot = agentEngine.processCycle(
                selectedSymbol = _selectedSymbol.value,
                ticks = brokerRepository.liveTicks.value,
                candlesBySymbol = brokerRepository.marketFeedClient.historicalCandles.value,
                riskConfig = _riskConfig.value,
                killSwitchArmed = _isArmed.value,
                goLiveApproved = _goLiveApproved.value,
                isBrokerAuthenticated = brokerRepository.profile.value.isAuthenticated,
                funds = brokerRepository.funds.value,
                feedStatus = brokerRepository.marketFeedClient.feedStatus.value,
                feedLatencyMs = brokerRepository.marketFeedClient.feedLatencyMs.value,
                rateTelemetry = brokerRepository.rateLimiter.telemetry.value,
                enabledGates = _enabledGates.value,
                manualOrderRequest = manualOrderRequest,
                liveOrderDispatcher = { sym, side, qty, price ->
                    brokerRepository.placeAngelOneLiveOrder(sym, side, qty, price)
                },
                livePositions = brokerRepository.positions.value
            )
            _pipelineSnapshot.value = snapshot
        }
    }

    fun selectSymbol(symbol: String) {
        _selectedSymbol.value = symbol
        scope.launch { runEngineCycle() }
    }

    fun forceRunCycle() {
        scope.launch {
            _isCycleRunning.value = true
            try {
                brokerRepository.refreshAccountAndMarket()
                runEngineCycle()
            } finally {
                _isCycleRunning.value = false
            }
        }
    }

    fun syncAccountNow() {
        scope.launch {
            _isCycleRunning.value = true
            try {
                brokerRepository.refreshAccountAndMarket()
                runEngineCycle()
            } finally {
                _isCycleRunning.value = false
            }
        }
    }

    fun placeManualStrategyOrder(symbol: String, side: String) {
        scope.launch {
            _isCycleRunning.value = true
            try {
                runEngineCycle(manualOrderRequest = symbol to side)
                if (brokerRepository.profile.value.isAuthenticated) {
                    brokerRepository.refreshAccountAndMarket()
                }
            } finally {
                _isCycleRunning.value = false
            }
        }
    }

    fun inspectAgent(phaseIndex: Int, agentIndex: Int): AgentInspection {
        return agentEngine.inspectAgent(
            phaseIndex = phaseIndex,
            agentIndex = agentIndex,
            snapshot = _pipelineSnapshot.value,
            ticks = brokerRepository.liveTicks.value
        )
    }

    suspend fun connectBroker(credentials: BrokerCredentials): Boolean {
        val ok = brokerRepository.authenticateAndSync(credentials)
        runEngineCycle()
        return ok
    }

    fun disconnectBroker() {
        brokerRepository.clearCredentials()
        _goLiveApproved.value = false
        scope.launch { runEngineCycle() }
    }

    fun toggleKillSwitch() {
        _isArmed.value = !_isArmed.value
        scope.launch { runEngineCycle() }
    }

    fun toggleGoLive() {
        _goLiveApproved.value = !_goLiveApproved.value
        scope.launch { runEngineCycle() }
    }

    fun updateRiskConfig(newConfig: RiskConfig) {
        _riskConfig.value = newConfig
        scope.launch { runEngineCycle() }
    }

    fun toggleValidationGate(gateName: String) {
        val current = _enabledGates.value.toMutableSet()
        if (current.contains(gateName)) current.remove(gateName) else current.add(gateName)
        _enabledGates.value = current
        scope.launch { runEngineCycle() }
    }

    fun setBackgroundServiceRunning(running: Boolean) {
        _isBackgroundServiceRunning.value = running
    }

    companion object {
        @Volatile
        private var instance: TradingEngineHost? = null

        fun get(context: Context): TradingEngineHost {
            return instance ?: synchronized(this) {
                instance ?: TradingEngineHost(context).also { instance = it }
            }
        }
    }
}
