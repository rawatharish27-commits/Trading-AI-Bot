package com.example.broker

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class LiveBrokerRepository(private val appContext: Context) {
    private val credentialManager = BrokerCredentialManager(appContext)
    val rateLimiter = RateLimiter()

    // Strict security: never attach body logging interceptor on authenticated broker traffic
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var activeAngelSession: AngelOneSession? = null
    @Volatile
    private var cachedIdentity: DeviceNetworkIdentity? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionStatus = MutableStateFlow("Paper Sandbox + Live NSE Feed")
    val connectionStatus: StateFlow<String> = _connectionStatus.asStateFlow()

    private val _profile = MutableStateFlow(BrokerProfile())
    val profile: StateFlow<BrokerProfile> = _profile.asStateFlow()

    private val _funds = MutableStateFlow(AccountFunds(currency = "INR"))
    val funds: StateFlow<AccountFunds> = _funds.asStateFlow()

    private val _positions = MutableStateFlow<List<BrokerPosition>>(emptyList())
    val positions: StateFlow<List<BrokerPosition>> = _positions.asStateFlow()

    private val _liveTicks = MutableStateFlow<Map<String, LiveTick>>(emptyMap())
    val liveTicks: StateFlow<Map<String, LiveTick>> = _liveTicks.asStateFlow()

    private val _savedCredentials = MutableStateFlow(credentialManager.getCredentials())
    val savedCredentials: StateFlow<BrokerCredentials> = _savedCredentials.asStateFlow()

    val marketFeedClient: MarketFeedClient = MarketFeedClient(
        client = client,
        rateLimiter = rateLimiter,
        onTokenRefreshNeeded = {
            val session = activeAngelSession ?: return@MarketFeedClient null
            val creds = _savedCredentials.value
            val baseUrl = creds.customEndpoint.ifBlank { BrokerType.ANGEL_ONE.defaultEndpoint }
            refreshAngelOneToken(baseUrl, session, resolveDeviceIdentity())
        }
    )

    init {
        marketFeedClient.startRealFeeds()
        scope.launch {
            marketFeedClient.tickStream.collect { tick ->
                val updated = _liveTicks.value.toMutableMap()
                updated[tick.displaySymbol] = tick
                _liveTicks.value = updated
            }
        }
        // Auto-reconnect Angel One on startup if Base32 TOTP secret & credentials are stored encrypted
        scope.launch {
            val saved = _savedCredentials.value
            val isBase32Secret = saved.totpKey.trim().length >= 8 && !saved.totpKey.trim().all { it.isDigit() }
            if (saved.brokerType == BrokerType.ANGEL_ONE &&
                saved.clientId.isNotBlank() &&
                saved.apiKey.isNotBlank() &&
                saved.pin.isNotBlank() &&
                isBase32Secret
            ) {
                authenticateAndSync(saved)
            }
        }
    }

    private fun resolveDeviceIdentity(): DeviceNetworkIdentity {
        return cachedIdentity ?: NetworkInfoHelper.resolveIdentity(appContext, client).also {
            cachedIdentity = it
        }
    }

    private fun currentIstTime(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }.format(Date())
    }

    suspend fun refreshAccountAndMarket() {
        marketFeedClient.refreshNow()
        val session = activeAngelSession
        val creds = _savedCredentials.value
        if (session != null && creds.brokerType == BrokerType.ANGEL_ONE) {
            val baseUrl = creds.customEndpoint.ifBlank { BrokerType.ANGEL_ONE.defaultEndpoint }
            val identity = resolveDeviceIdentity()
            withContext(Dispatchers.IO) {
                fetchAngelOneProfile(baseUrl, session, creds, identity, currentIstTime())
                val activeAfterProfile = activeAngelSession ?: session
                fetchAngelOneFunds(baseUrl, activeAfterProfile, identity)
                fetchAngelOnePositions(baseUrl, activeAfterProfile, identity)
            }
        }
    }

    suspend fun authenticateAndSync(credentials: BrokerCredentials): Boolean = withContext(Dispatchers.IO) {
        if (credentials.clientId.isBlank() || credentials.apiKey.isBlank()) {
            _connectionStatus.value = "Validation Error: Client ID and SmartAPI Key are required"
            return@withContext false
        }
        if (credentials.pin.isBlank()) {
            _connectionStatus.value = "Validation Error: MPIN / PIN is required"
            return@withContext false
        }

        rateLimiter.acquireToken(ApiRateBucket.AUTH)
        _connectionStatus.value = "Encrypting Credentials & Authenticating..."

        credentialManager.saveCredentials(credentials)
        _savedCredentials.value = credentials

        val resolvedOtp = if (credentials.totpKey.isNotBlank()) {
            TotpGenerator.resolveOtp(credentials.totpKey)
        } else ""

        if (credentials.brokerType == BrokerType.ANGEL_ONE && resolvedOtp.length != 6) {
            _connectionStatus.value = "Validation Error: Enter Base32 TOTP Secret or 6-digit OTP"
            return@withContext false
        }

        val baseUrl = credentials.customEndpoint.ifBlank { credentials.brokerType.defaultEndpoint }
        val nowStr = currentIstTime()

        return@withContext try {
            when (credentials.brokerType) {
                BrokerType.ANGEL_ONE -> syncAngelOne(baseUrl, credentials, resolvedOtp, nowStr)
                BrokerType.ZERODHA_KITE -> syncZerodha(baseUrl, credentials, resolvedOtp, nowStr)
                BrokerType.UPSTOX -> syncUpstox(baseUrl, credentials, nowStr)
                BrokerType.ALPACA -> syncAlpaca(baseUrl, credentials, nowStr)
                BrokerType.BINANCE -> syncBinance(baseUrl, credentials, nowStr)
                BrokerType.CUSTOM -> syncCustom(baseUrl, credentials, resolvedOtp, nowStr)
            }
        } catch (e: Exception) {
            _connectionStatus.value = "Broker Network Error: ${e.localizedMessage}"
            false
        }
    }

    private suspend fun syncAngelOne(baseUrl: String, creds: BrokerCredentials, totp: String, nowStr: String): Boolean {
        val identity = resolveDeviceIdentity()
        rateLimiter.acquireToken(ApiRateBucket.AUTH)

        val payload = JSONObject().apply {
            put("clientcode", creds.clientId)
            put("password", creds.pin)
            put("totp", totp)
        }.toString()

        val req = Request.Builder()
            .url("$baseUrl/rest/auth/angelbroking/user/v1/loginByPassword")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("X-UserType", "USER")
            .header("X-SourceID", "WEB")
            .header("X-ClientLocalIP", identity.localIp)
            .header("X-ClientPublicIP", identity.publicIp)
            .header("X-MACAddress", identity.macAddress)
            .header("X-PrivateKey", creds.apiKey)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 429) {
                rateLimiter.reportRateLimitHit(ApiRateBucket.AUTH)
                _connectionStatus.value = "Angel One Rate Limited (HTTP 429) — Wait 2s & Retry"
                return false
            }
            val json = JSONObject(body.ifBlank { "{}" })
            if (!resp.isSuccessful || !json.optBoolean("status", false)) {
                val msg = json.optString("message", "HTTP ${resp.code}").ifBlank { "HTTP ${resp.code}" }
                val errCode = json.optString("errorcode", "")
                _connectionStatus.value = "Angel One Auth Failed ($errCode): $msg"
                _profile.value = _profile.value.copy(lastApiMessage = "loginByPassword [$errCode]: $msg")
                return false
            }

            val data = json.optJSONObject("data") ?: JSONObject()
            val cleanJwt = data.optString("jwtToken").removePrefix("Bearer ").trim()
            val refresh = data.optString("refreshToken").trim()
            val feed = data.optString("feedToken").trim()
            if (cleanJwt.isBlank()) {
                _connectionStatus.value = "Angel One Auth Error: Empty JWT token in response"
                return false
            }

            val session = AngelOneSession(
                clientCode = creds.clientId,
                apiKey = creds.apiKey,
                jwtToken = cleanJwt,
                refreshToken = refresh,
                feedToken = feed
            )
            activeAngelSession = session

            _connectionStatus.value = "Authenticated! Fetching Profile, RMS Funds & SmartStream..."
            fetchAngelOneProfile(baseUrl, session, creds, identity, nowStr)
            fetchAngelOneFunds(baseUrl, session, identity)
            fetchAngelOnePositions(baseUrl, session, identity)
            marketFeedClient.attachAngelOneSession(session, identity)

            _connectionStatus.value = "Connected & Synced (Angel One NSE Live)"
            return true
        }
    }

    private suspend fun refreshAngelOneToken(
        baseUrl: String,
        session: AngelOneSession,
        identity: DeviceNetworkIdentity
    ): AngelOneSession? {
        if (session.refreshToken.isBlank()) return null
        rateLimiter.acquireToken(ApiRateBucket.AUTH)
        val payload = JSONObject().apply { put("refreshToken", session.refreshToken) }.toString()
        val req = Request.Builder()
            .url("$baseUrl/rest/auth/angelbroking/jwt/v1/generateTokens")
            .header("Authorization", "Bearer ${session.jwtToken}")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("X-UserType", "USER")
            .header("X-SourceID", "WEB")
            .header("X-ClientLocalIP", identity.localIp)
            .header("X-ClientPublicIP", identity.publicIp)
            .header("X-MACAddress", identity.macAddress)
            .header("X-PrivateKey", session.apiKey)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 429) {
                    rateLimiter.reportRateLimitHit(ApiRateBucket.AUTH)
                    return null
                }
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!json.optBoolean("status", false)) return null
                val data = json.optJSONObject("data") ?: return null
                val nextJwt = data.optString("jwtToken").removePrefix("Bearer ").trim()
                if (nextJwt.isBlank()) return null
                session.copy(
                    jwtToken = nextJwt,
                    refreshToken = data.optString("refreshToken", session.refreshToken),
                    feedToken = data.optString("feedToken", session.feedToken),
                    createdAtMs = System.currentTimeMillis()
                ).also { updated ->
                    activeAngelSession = updated
                    marketFeedClient.attachAngelOneSession(updated, identity)
                }
            }
        }.getOrNull()
    }

    private suspend fun fetchAngelOneProfile(
        baseUrl: String,
        session: AngelOneSession,
        creds: BrokerCredentials,
        identity: DeviceNetworkIdentity,
        nowStr: String,
        allowRetry: Boolean = true
    ) {
        rateLimiter.acquireToken(ApiRateBucket.ORDER)
        val req = Request.Builder()
            .url("$baseUrl/rest/secure/angelbroking/user/v1/getProfile")
            .header("Authorization", "Bearer ${session.jwtToken}")
            .header("Accept", "application/json")
            .header("X-UserType", "USER")
            .header("X-SourceID", "WEB")
            .header("X-ClientLocalIP", identity.localIp)
            .header("X-ClientPublicIP", identity.publicIp)
            .header("X-MACAddress", identity.macAddress)
            .header("X-PrivateKey", session.apiKey)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 && allowRetry) {
                    val refreshed = refreshAngelOneToken(baseUrl, session, identity)
                    if (refreshed != null) {
                        fetchAngelOneProfile(baseUrl, refreshed, creds, identity, nowStr, allowRetry = false)
                    }
                    return
                }
                if (resp.code == 429) {
                    rateLimiter.reportRateLimitHit(ApiRateBucket.ORDER)
                    return
                }
                if (!resp.isSuccessful) {
                    _profile.value = BrokerProfile(
                        userId = creds.clientId,
                        userName = "Angel One ${creds.clientId}",
                        email = creds.clientId,
                        broker = "Angel One SmartAPI",
                        exchanges = listOf("NSE", "BSE", "NFO"),
                        isAuthenticated = true,
                        lastSyncTime = nowStr,
                        lastApiMessage = "getProfile HTTP ${resp.code}"
                    )
                    return
                }
                _profile.value = parseAngelOneProfile(resp.body?.string().orEmpty(), creds.clientId, nowStr)
            }
        }
    }

    private suspend fun fetchAngelOneFunds(
        baseUrl: String,
        session: AngelOneSession,
        identity: DeviceNetworkIdentity,
        allowRetry: Boolean = true
    ) {
        rateLimiter.acquireToken(ApiRateBucket.ORDER)
        val req = Request.Builder()
            .url("$baseUrl/rest/secure/angelbroking/user/v1/getRMS")
            .header("Authorization", "Bearer ${session.jwtToken}")
            .header("Accept", "application/json")
            .header("X-UserType", "USER")
            .header("X-SourceID", "WEB")
            .header("X-ClientLocalIP", identity.localIp)
            .header("X-ClientPublicIP", identity.publicIp)
            .header("X-MACAddress", identity.macAddress)
            .header("X-PrivateKey", session.apiKey)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 && allowRetry) {
                    val refreshed = refreshAngelOneToken(baseUrl, session, identity)
                    if (refreshed != null) {
                        fetchAngelOneFunds(baseUrl, refreshed, identity, allowRetry = false)
                    }
                    return
                }
                if (resp.code == 429) {
                    rateLimiter.reportRateLimitHit(ApiRateBucket.ORDER)
                    return
                }
                if (!resp.isSuccessful) return
                parseAngelOneFunds(resp.body?.string().orEmpty())?.let { _funds.value = it }
            }
        }
    }

    private suspend fun fetchAngelOnePositions(
        baseUrl: String,
        session: AngelOneSession,
        identity: DeviceNetworkIdentity,
        allowRetry: Boolean = true
    ) {
        rateLimiter.acquireToken(ApiRateBucket.ORDER)
        val req = Request.Builder()
            .url("$baseUrl/rest/secure/angelbroking/order/v1/getPosition")
            .header("Authorization", "Bearer ${session.jwtToken}")
            .header("Accept", "application/json")
            .header("X-UserType", "USER")
            .header("X-SourceID", "WEB")
            .header("X-ClientLocalIP", identity.localIp)
            .header("X-ClientPublicIP", identity.publicIp)
            .header("X-MACAddress", identity.macAddress)
            .header("X-PrivateKey", session.apiKey)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 && allowRetry) {
                    val refreshed = refreshAngelOneToken(baseUrl, session, identity)
                    if (refreshed != null) {
                        fetchAngelOnePositions(baseUrl, refreshed, identity, allowRetry = false)
                    }
                    return
                }
                if (resp.code == 429) {
                    rateLimiter.reportRateLimitHit(ApiRateBucket.ORDER)
                    return
                }
                if (!resp.isSuccessful) return
                _positions.value = parseAngelOnePositions(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun placeAngelOneLiveOrder(
        displaySymbol: String,
        side: String,
        quantity: Int,
        price: Double
    ): BrokerOrderResult = withContext(Dispatchers.IO) {
        val session = activeAngelSession
            ?: return@withContext BrokerOrderResult(false, "", "Angel One session not active")
        val inst = NseWatchlist.byDisplaySymbol(displaySymbol)
            ?: return@withContext BrokerOrderResult(false, "", "Unknown NSE instrument: $displaySymbol")
        if (inst.isIndex) {
            return@withContext BrokerOrderResult(false, "", "Spot index $displaySymbol cannot be ordered directly; select NSE equity")
        }

        rateLimiter.acquireToken(ApiRateBucket.ORDER)
        val identity = resolveDeviceIdentity()
        val creds = _savedCredentials.value
        val baseUrl = creds.customEndpoint.ifBlank { BrokerType.ANGEL_ONE.defaultEndpoint }
        val payload = JSONObject().apply {
            put("variety", "NORMAL")
            put("tradingsymbol", inst.tradingSymbol)
            put("symboltoken", inst.angelToken)
            put("transactiontype", side)
            put("exchange", inst.exchange)
            put("ordertype", "MARKET")
            put("producttype", "INTRADAY")
            put("duration", "DAY")
            put("price", "0")
            put("squareoff", "0")
            put("stoploss", "0")
            put("quantity", quantity.coerceAtLeast(1).toString())
        }.toString()

        return@withContext try {
            val req = Request.Builder()
                .url("$baseUrl/rest/secure/angelbroking/order/v1/placeOrder")
                .header("Authorization", "Bearer ${session.jwtToken}")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-UserType", "USER")
                .header("X-SourceID", "WEB")
                .header("X-ClientLocalIP", identity.localIp)
                .header("X-ClientPublicIP", identity.publicIp)
                .header("X-MACAddress", identity.macAddress)
                .header("X-PrivateKey", session.apiKey)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 429) rateLimiter.reportRateLimitHit(ApiRateBucket.ORDER)
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                val ok = resp.isSuccessful && json.optBoolean("status", false)
                val orderId = json.optJSONObject("data")?.optString("orderid", "").orEmpty()
                val msg = json.optString("message", "HTTP ${resp.code}")
                BrokerOrderResult(ok, orderId, msg)
            }
        } catch (e: Exception) {
            BrokerOrderResult(false, "", e.localizedMessage ?: "Order error")
        }
    }

    private suspend fun syncZerodha(baseUrl: String, creds: BrokerCredentials, totp: String, nowStr: String): Boolean {
        rateLimiter.acquireToken(ApiRateBucket.AUTH)
        val authHeader = "token ${creds.apiKey}:${creds.apiSecret.ifBlank { creds.pin }}"
        val req = Request.Builder()
            .url("$baseUrl/user/profile")
            .header("X-Kite-Version", "3")
            .header("Authorization", authHeader)
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                _connectionStatus.value = "Kite Auth HTTP ${resp.code} (OTP=${totp.ifBlank { "N/A" }})"
                return false
            }
            val data = JSONObject(body).optJSONObject("data") ?: JSONObject()
            _profile.value = BrokerProfile(
                userId = data.optString("user_id", creds.clientId),
                userName = data.optString("user_name", creds.clientId),
                email = data.optString("email", ""),
                broker = "Zerodha Kite",
                exchanges = listOf("NSE", "BSE", "NFO", "MCX"),
                isAuthenticated = true,
                lastSyncTime = nowStr
            )
            fetchZerodhaMargins(baseUrl, authHeader)
            _connectionStatus.value = "Connected & Synced (Zerodha Kite Live)"
            return true
        }
    }

    private suspend fun fetchZerodhaMargins(baseUrl: String, authHeader: String) {
        rateLimiter.acquireToken(ApiRateBucket.ORDER)
        val req = Request.Builder()
            .url("$baseUrl/user/margins")
            .header("X-Kite-Version", "3")
            .header("Authorization", authHeader)
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return
            val equity = JSONObject(resp.body?.string().orEmpty())
                .optJSONObject("data")?.optJSONObject("equity") ?: return
            val avail = equity.optJSONObject("available")
            val util = equity.optJSONObject("utilised")
            val cash = avail?.optDouble("cash", 0.0) ?: 0.0
            val collateral = avail?.optDouble("collateral", 0.0) ?: 0.0
            val debits = util?.optDouble("debits", 0.0) ?: 0.0
            _funds.value = AccountFunds(
                availableCash = cash,
                utilizedMargin = debits,
                totalCollateral = collateral,
                netEquity = equity.optDouble("net", cash + collateral),
                currency = "INR"
            )
        }
    }

    private suspend fun syncUpstox(baseUrl: String, creds: BrokerCredentials, nowStr: String): Boolean {
        rateLimiter.acquireToken(ApiRateBucket.AUTH)
        val token = creds.apiSecret.ifBlank { creds.pin }
        val req = Request.Builder()
            .url("$baseUrl/user/profile")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                _connectionStatus.value = "Upstox Auth HTTP ${resp.code}: Check Bearer Token"
                return false
            }
            val data = JSONObject(body).optJSONObject("data") ?: JSONObject()
            _profile.value = BrokerProfile(
                userId = data.optString("user_id", creds.clientId),
                userName = data.optString("user_name", creds.clientId),
                email = data.optString("email", ""),
                broker = "Upstox v2",
                exchanges = listOf("NSE", "BSE", "NFO", "MCX"),
                isAuthenticated = true,
                lastSyncTime = nowStr
            )
            _connectionStatus.value = "Connected & Synced (Upstox Live)"
            return true
        }
    }

    private suspend fun syncAlpaca(baseUrl: String, creds: BrokerCredentials, nowStr: String): Boolean {
        rateLimiter.acquireToken(ApiRateBucket.AUTH)
        val req = Request.Builder()
            .url("$baseUrl/v2/account")
            .header("APCA-API-KEY-ID", creds.apiKey)
            .header("APCA-API-SECRET-KEY", creds.apiSecret.ifBlank { creds.pin })
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                _connectionStatus.value = "Alpaca Auth Failed (HTTP ${resp.code})"
                return false
            }
            val json = JSONObject(body)
            _profile.value = BrokerProfile(
                userId = json.optString("account_number", creds.clientId),
                userName = "Alpaca ${json.optString("status", "ACTIVE")}",
                email = creds.clientId,
                broker = "Alpaca Markets",
                exchanges = listOf("US Equities", "Crypto"),
                isAuthenticated = true,
                lastSyncTime = nowStr
            )
            _funds.value = AccountFunds(
                availableCash = json.optString("cash").toDoubleOrNull() ?: 0.0,
                utilizedMargin = json.optString("initial_margin").toDoubleOrNull() ?: 0.0,
                totalCollateral = json.optString("buying_power").toDoubleOrNull() ?: 0.0,
                netEquity = json.optString("equity").toDoubleOrNull() ?: 0.0,
                currency = json.optString("currency", "USD")
            )
            _connectionStatus.value = "Connected & Synced (Alpaca Live)"
            return true
        }
    }

    private suspend fun syncBinance(baseUrl: String, creds: BrokerCredentials, nowStr: String): Boolean {
        rateLimiter.acquireToken(ApiRateBucket.AUTH)
        val ts = System.currentTimeMillis()
        val query = "timestamp=$ts"
        val sig = hmacSha256(creds.apiSecret.ifBlank { creds.pin }, query)
        val req = Request.Builder()
            .url("$baseUrl/api/v3/account?$query&signature=$sig")
            .header("X-MBX-APIKEY", creds.apiKey)
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                _connectionStatus.value = "Binance Auth Failed (HTTP ${resp.code})"
                return false
            }
            val json = JSONObject(body)
            val balances = json.optJSONArray("balances")
            var usdtFree = 0.0
            var usdtLocked = 0.0
            if (balances != null) {
                for (i in 0 until balances.length()) {
                    val b = balances.getJSONObject(i)
                    if (b.optString("asset") == "USDT") {
                        usdtFree = b.optString("free").toDoubleOrNull() ?: 0.0
                        usdtLocked = b.optString("locked").toDoubleOrNull() ?: 0.0
                        break
                    }
                }
            }
            _profile.value = BrokerProfile(
                userId = creds.clientId,
                userName = json.optString("accountType", "SPOT"),
                email = "UID ${creds.clientId}",
                broker = "Binance Spot",
                exchanges = listOf("SPOT", "USDT-M"),
                isAuthenticated = true,
                lastSyncTime = nowStr
            )
            _funds.value = AccountFunds(
                availableCash = usdtFree,
                utilizedMargin = usdtLocked,
                totalCollateral = usdtFree + usdtLocked,
                netEquity = usdtFree + usdtLocked,
                currency = "USDT"
            )
            _connectionStatus.value = "Connected & Synced (Binance Live)"
            return true
        }
    }

    private suspend fun syncCustom(baseUrl: String, creds: BrokerCredentials, totp: String, nowStr: String): Boolean {
        if (baseUrl.isBlank()) {
            _connectionStatus.value = "Custom Endpoint URL required"
            return false
        }
        rateLimiter.acquireToken(ApiRateBucket.AUTH)
        val req = Request.Builder()
            .url(baseUrl)
            .header("X-Client-Id", creds.clientId)
            .header("X-Api-Key", creds.apiKey)
            .header("X-Totp", totp)
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                _connectionStatus.value = "Custom Broker HTTP ${resp.code}"
                return false
            }
            _profile.value = BrokerProfile(
                userId = creds.clientId,
                userName = creds.clientId,
                email = baseUrl,
                broker = creds.brokerName,
                exchanges = listOf("NSE"),
                isAuthenticated = true,
                lastSyncTime = nowStr
            )
            _connectionStatus.value = "Connected & Synced (${creds.brokerName})"
            return true
        }
    }

    fun clearCredentials() {
        activeAngelSession = null
        marketFeedClient.detachAngelOneSession()
        credentialManager.clearCredentials()
        _savedCredentials.value = BrokerCredentials()
        _profile.value = BrokerProfile()
        _funds.value = AccountFunds(currency = "INR")
        _positions.value = emptyList()
        _connectionStatus.value = "Disconnected (Credentials Wiped)"
    }

    private fun hmacSha256(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
        return mac.doFinal(data.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    companion object {
        fun parseAngelOneProfile(rawBody: String, fallbackClientId: String, nowStr: String): BrokerProfile {
            val root = JSONObject(rawBody.ifBlank { "{}" })
            val data = root.optJSONObject("data") ?: JSONObject()
            val exchArray = data.optJSONArray("exchanges")
            val exchanges = mutableListOf<String>()
            if (exchArray != null) {
                for (i in 0 until exchArray.length()) exchanges.add(exchArray.optString(i))
            }
            val prodArray = data.optJSONArray("products")
            val products = mutableListOf<String>()
            if (prodArray != null) {
                for (i in 0 until prodArray.length()) products.add(prodArray.optString(i))
            }
            return BrokerProfile(
                userId = data.optString("clientcode", fallbackClientId).ifBlank { fallbackClientId },
                userName = data.optString("name", fallbackClientId).ifBlank { fallbackClientId },
                email = data.optString("email", data.optString("mobileno", "—")),
                broker = "Angel One SmartAPI",
                exchanges = if (exchanges.isEmpty()) listOf("NSE", "NFO", "BSE") else exchanges,
                products = products,
                isAuthenticated = true,
                lastSyncTime = nowStr,
                lastApiMessage = root.optString("message", "SUCCESS")
            )
        }

        fun parseAngelOneFunds(rawBody: String): AccountFunds? {
            val data = JSONObject(rawBody.ifBlank { "{}" }).optJSONObject("data") ?: return null
            val net = data.optString("net").toDoubleOrNull() ?: 0.0
            val avail = data.optString("availablecash").toDoubleOrNull() ?: net
            val limitMargin = data.optString("availablelimitmargin").toDoubleOrNull() ?: 0.0
            val util = data.optString("utiliseddebits").toDoubleOrNull() ?: 0.0
            val coll = data.optString("collateral").toDoubleOrNull() ?: 0.0
            val m2m = data.optString("m2munrealized").toDoubleOrNull() ?: 0.0
            val effectiveCash = if (avail > 0.0) avail else maxOf(net, limitMargin)
            val effectiveEquity = if (net > 0.0) net else effectiveCash
            return AccountFunds(
                availableCash = effectiveCash,
                utilizedMargin = util,
                totalCollateral = coll,
                netEquity = effectiveEquity,
                m2mUnrealized = m2m,
                currency = "INR"
            )
        }

        fun parseAngelOnePositions(rawBody: String): List<BrokerPosition> {
            val arr = JSONObject(rawBody.ifBlank { "{}" }).optJSONArray("data") ?: return emptyList()
            val list = mutableListOf<BrokerPosition>()
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                list.add(
                    BrokerPosition(
                        tradingSymbol = p.optString("tradingsymbol"),
                        exchange = p.optString("exchange", "NSE"),
                        productType = p.optString("producttype", "INTRADAY"),
                        netQty = p.optString("netqty", "0").toIntOrNull() ?: 0,
                        avgPrice = p.optString("totalbuyavgprice", "0").toDoubleOrNull() ?: 0.0,
                        ltp = p.optString("ltp", "0").toDoubleOrNull() ?: 0.0,
                        pnl = p.optString("pnl", "0").toDoubleOrNull() ?: 0.0
                    )
                )
            }
            return list
        }
    }
}
