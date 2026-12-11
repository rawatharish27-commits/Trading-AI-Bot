package com.example.broker

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "NseMarketFeedClient"

class MarketFeedClient(
    private val client: OkHttpClient,
    private val rateLimiter: RateLimiter
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var angelWebSocket: WebSocket? = null
    private var pollingJob: Job? = null
    private var heartbeatJob: Job? = null
    @Volatile
    private var angelSession: AngelOneSession? = null
    @Volatile
    private var networkIdentity: DeviceNetworkIdentity = DeviceNetworkIdentity("192.168.1.10", "127.0.0.1", "02:1A:2B:3C:4D:5E")

    private val _tickStream = MutableSharedFlow<LiveTick>(
        replay = 0,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val tickStream: SharedFlow<LiveTick> = _tickStream.asSharedFlow()

    private val _feedStatus = MutableStateFlow("CONNECTING NSE")
    val feedStatus: StateFlow<String> = _feedStatus.asStateFlow()

    private val _feedLatencyMs = MutableStateFlow(0L)
    val feedLatencyMs: StateFlow<Long> = _feedLatencyMs.asStateFlow()

    private val _historicalCandles = MutableStateFlow<Map<String, List<HistoricalCandle>>>(emptyMap())
    val historicalCandles: StateFlow<Map<String, List<HistoricalCandle>>> = _historicalCandles.asStateFlow()

    private val bufferDrops = AtomicInteger(0)

    fun startRealFeeds() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            var cycle = 0
            while (isActive) {
                val session = angelSession
                if (session != null) {
                    if (cycle % 6 == 0 || _historicalCandles.value.isEmpty()) {
                        fetchAngelOneHistoricalCandles(session)
                    }
                    // If SmartStream WSS is not open, poll batched quote REST at 1 req/cycle
                    if (angelWebSocket == null) {
                        fetchAngelOneQuotes(session)
                    }
                } else {
                    fetchYahooNseBatch(includeCandles = (cycle % 4 == 0 || _historicalCandles.value.isEmpty()))
                }
                cycle++
                delay(4000L)
            }
        }
    }

    fun attachAngelOneSession(session: AngelOneSession, identity: DeviceNetworkIdentity) {
        angelSession = session
        networkIdentity = identity
        scope.launch {
            fetchAngelOneHistoricalCandles(session)
            fetchAngelOneQuotes(session)
            connectAngelOneSmartStream(session)
        }
    }

    fun detachAngelOneSession() {
        angelSession = null
        heartbeatJob?.cancel()
        angelWebSocket?.close(1000, "Angel One disconnected")
        angelWebSocket = null
        _feedStatus.value = "LIVE NSE FEED"
    }

    fun stop() {
        pollingJob?.cancel()
        heartbeatJob?.cancel()
        angelWebSocket?.close(1000, "Shutdown")
        angelWebSocket = null
    }

    suspend fun refreshNow() {
        val session = angelSession
        if (session != null) {
            fetchAngelOneQuotes(session)
            fetchAngelOneHistoricalCandles(session)
        } else {
            fetchYahooNseBatch(includeCandles = true)
        }
    }

    private suspend fun fetchYahooNseBatch(includeCandles: Boolean) {
        var successCount = 0
        for (inst in NseWatchlist.instruments) {
            rateLimiter.acquireToken(ApiRateBucket.CANDLE)
            try {
                val t0 = System.currentTimeMillis()
                val req = Request.Builder()
                    .url("https://query1.finance.yahoo.com/v8/finance/chart/${inst.yahooSymbol}?interval=15m&range=5d")
                    .header("User-Agent", "Mozilla/5.0 (Android; AgentTrade NSE)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    _feedLatencyMs.value = System.currentTimeMillis() - t0
                    if (resp.code == 429) {
                        rateLimiter.reportRateLimitHit(ApiRateBucket.CANDLE)
                        return@use
                    }
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string() ?: return@use
                    val chart = JSONObject(body).optJSONObject("chart")
                    val results = chart?.optJSONArray("result") ?: return@use
                    if (results.length() == 0) return@use
                    val res = results.getJSONObject(0)
                    val meta = res.optJSONObject("meta") ?: return@use

                    val ltp = meta.optDouble("regularMarketPrice", 0.0)
                    val prevClose = meta.optDouble("chartPreviousClose", meta.optDouble("previousClose", ltp))
                    val regVol = meta.optDouble("regularMarketVolume", 0.0)
                    val rawBid = meta.optDouble("bid", 0.0)
                    val rawAsk = meta.optDouble("ask", 0.0)
                    val hasRealDepth = rawBid > 0.0 && rawAsk > 0.0 && rawAsk >= rawBid
                    val bid = if (hasRealDepth) rawBid else ltp
                    val ask = if (hasRealDepth) rawAsk else ltp
                    val spreadBps = if (hasRealDepth && ltp > 0.0) ((ask - bid) / ltp) * 10_000.0 else 0.0
                    val chgPct = if (prevClose > 0) ((ltp - prevClose) / prevClose) * 100.0 else 0.0

                    if (includeCandles) {
                        val candles = parseYahooCandles(res)
                        if (candles.isNotEmpty()) {
                            val updated = _historicalCandles.value.toMutableMap()
                            updated[inst.displaySymbol] = candles
                            _historicalCandles.value = updated
                        }
                    }

                    if (ltp > 0.0) {
                        successCount++
                        emitTickSafely(
                            LiveTick(
                                symbol = inst.tradingSymbol,
                                displaySymbol = inst.displaySymbol,
                                exchange = inst.exchange,
                                token = inst.angelToken,
                                ltp = ltp,
                                prevClose = prevClose,
                                changePercent = chgPct,
                                volume = regVol,
                                timestamp = System.currentTimeMillis(),
                                bid = bid,
                                ask = ask,
                                spreadBps = spreadBps,
                                source = "NSE EXCHANGE",
                                isSyntheticSpread = !hasRealDepth
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "NSE feed error for ${inst.displaySymbol}: ${e.message}")
            }
        }
        if (angelSession == null) {
            _feedStatus.value = if (successCount > 0) "LIVE NSE FEED ($successCount/${NseWatchlist.instruments.size})" else "RECONNECTING NSE"
        }
    }

    private fun parseYahooCandles(res: JSONObject): List<HistoricalCandle> {
        val timestamps = res.optJSONArray("timestamp") ?: return emptyList()
        val quote = res.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0) ?: return emptyList()
        val opens = quote.optJSONArray("open") ?: return emptyList()
        val highs = quote.optJSONArray("high") ?: return emptyList()
        val lows = quote.optJSONArray("low") ?: return emptyList()
        val closes = quote.optJSONArray("close") ?: return emptyList()
        val volumes = quote.optJSONArray("volume")

        val list = mutableListOf<HistoricalCandle>()
        for (i in 0 until timestamps.length()) {
            if (opens.isNull(i) || highs.isNull(i) || lows.isNull(i) || closes.isNull(i)) continue
            val o = opens.optDouble(i, Double.NaN)
            val h = highs.optDouble(i, Double.NaN)
            val l = lows.optDouble(i, Double.NaN)
            val c = closes.optDouble(i, Double.NaN)
            val v = if (volumes != null && !volumes.isNull(i)) volumes.optDouble(i, 0.0) else 0.0
            if (o.isNaN() || h.isNaN() || l.isNaN() || c.isNaN() || c <= 0.0) continue
            list.add(
                HistoricalCandle(
                    timestamp = timestamps.getLong(i) * 1000L,
                    open = o,
                    high = h,
                    low = l,
                    close = c,
                    volume = v
                )
            )
        }
        return list.takeLast(80)
    }

    private suspend fun fetchAngelOneQuotes(session: AngelOneSession) {
        rateLimiter.acquireToken(ApiRateBucket.QUOTE)
        try {
            val t0 = System.currentTimeMillis()
            val tokens = JSONArray(NseWatchlist.instruments.map { it.angelToken })
            val payload = JSONObject().apply {
                put("mode", "FULL")
                put("exchangeTokens", JSONObject().apply {
                    put("NSE", tokens)
                })
            }.toString()

            val req = Request.Builder()
                .url("https://apiconnect.angelone.in/rest/secure/angelbroking/market/v1/quote/")
                .header("Authorization", "Bearer ${session.jwtToken}")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-UserType", "USER")
                .header("X-SourceID", "WEB")
                .header("X-ClientLocalIP", networkIdentity.localIp)
                .header("X-ClientPublicIP", networkIdentity.publicIp)
                .header("X-MACAddress", networkIdentity.macAddress)
                .header("X-PrivateKey", session.apiKey)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                _feedLatencyMs.value = System.currentTimeMillis() - t0
                if (resp.code == 429) {
                    rateLimiter.reportRateLimitHit(ApiRateBucket.QUOTE)
                    return
                }
                if (!resp.isSuccessful) {
                    fetchYahooNseBatch(includeCandles = false)
                    return
                }
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!json.optBoolean("status", false)) {
                    fetchYahooNseBatch(includeCandles = false)
                    return
                }
                val fetched = json.optJSONObject("data")?.optJSONArray("fetched") ?: return
                for (i in 0 until fetched.length()) {
                    val item = fetched.getJSONObject(i)
                    val token = item.optString("symbolToken")
                    val inst = NseWatchlist.byToken(token) ?: continue
                    val ltp = item.optDouble("ltp", 0.0)
                    val close = item.optDouble("close", ltp)
                    val vol = item.optDouble("tradeVolume", 0.0)
                    val depth = item.optJSONObject("depth")
                    val rawBid = depth?.optJSONArray("buy")?.optJSONObject(0)?.optDouble("price", 0.0) ?: 0.0
                    val rawAsk = depth?.optJSONArray("sell")?.optJSONObject(0)?.optDouble("price", 0.0) ?: 0.0
                    val hasRealDepth = rawBid > 0.0 && rawAsk > 0.0 && rawAsk >= rawBid
                    val bid = if (hasRealDepth) rawBid else ltp
                    val ask = if (hasRealDepth) rawAsk else ltp
                    val spreadBps = if (hasRealDepth && ltp > 0.0) ((ask - bid) / ltp) * 10_000.0 else 0.0
                    val chg = if (close > 0) ((ltp - close) / close) * 100.0 else 0.0

                    if (ltp > 0.0) {
                        emitTickSafely(
                            LiveTick(
                                symbol = inst.tradingSymbol,
                                displaySymbol = inst.displaySymbol,
                                exchange = "NSE",
                                token = token,
                                ltp = ltp,
                                prevClose = close,
                                changePercent = chg,
                                volume = vol,
                                timestamp = System.currentTimeMillis(),
                                bid = bid,
                                ask = ask,
                                spreadBps = spreadBps,
                                source = "ANGEL SMARTAPI",
                                isSyntheticSpread = !hasRealDepth
                            )
                        )
                    }
                }
                if (angelWebSocket == null) {
                    _feedStatus.value = "ANGEL SMARTAPI REST"
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Angel One quote fetch fallback: ${e.message}")
            fetchYahooNseBatch(includeCandles = false)
        }
    }

    private suspend fun fetchAngelOneHistoricalCandles(session: AngelOneSession) {
        val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = ist }
        val now = Date()
        val from = Date(now.time - 5L * 24L * 3600L * 1000L)

        for (inst in NseWatchlist.instruments) {
            rateLimiter.acquireToken(ApiRateBucket.CANDLE)
            try {
                val payload = JSONObject().apply {
                    put("exchange", inst.exchange)
                    put("symboltoken", inst.angelToken)
                    put("interval", "FIFTEEN_MINUTE")
                    put("fromdate", fmt.format(from))
                    put("todate", fmt.format(now))
                }.toString()

                val req = Request.Builder()
                    .url("https://apiconnect.angelone.in/rest/secure/angelbroking/historical/v1/getCandleData")
                    .header("Authorization", "Bearer ${session.jwtToken}")
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("X-UserType", "USER")
                    .header("X-SourceID", "WEB")
                    .header("X-ClientLocalIP", networkIdentity.localIp)
                    .header("X-ClientPublicIP", networkIdentity.publicIp)
                    .header("X-MACAddress", networkIdentity.macAddress)
                    .header("X-PrivateKey", session.apiKey)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (resp.code == 429) {
                        rateLimiter.reportRateLimitHit(ApiRateBucket.CANDLE)
                        return@use
                    }
                    if (!resp.isSuccessful) return@use
                    val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                    if (!json.optBoolean("status", false)) return@use
                    val data = json.optJSONArray("data") ?: return@use
                    val candles = mutableListOf<HistoricalCandle>()
                    val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US)
                    for (i in 0 until data.length()) {
                        val row = data.getJSONArray(i)
                        val tsStr = row.optString(0)
                        val ts = runCatching { isoFmt.parse(tsStr)?.time }.getOrNull() ?: (System.currentTimeMillis() - (data.length() - i) * 900_000L)
                        candles.add(
                            HistoricalCandle(
                                timestamp = ts,
                                open = row.getDouble(1),
                                high = row.getDouble(2),
                                low = row.getDouble(3),
                                close = row.getDouble(4),
                                volume = row.optDouble(5, 0.0)
                            )
                        )
                    }
                    if (candles.isNotEmpty()) {
                        val updated = _historicalCandles.value.toMutableMap()
                        updated[inst.displaySymbol] = candles.takeLast(80)
                        _historicalCandles.value = updated
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Angel One candle skip for ${inst.displaySymbol}: ${e.message}")
            }
        }
        if (_historicalCandles.value.isEmpty()) {
            fetchYahooNseBatch(includeCandles = true)
        }
    }

    private fun connectAngelOneSmartStream(session: AngelOneSession) {
        // Respect Angel One max 3 WebSocket limit by always closing prior instance cleanly
        heartbeatJob?.cancel()
        angelWebSocket?.close(1000, "Replacing stream")
        angelWebSocket = null

        val req = Request.Builder()
            .url("wss://smartapisocket.angelone.in/smart-stream")
            .header("Authorization", "Bearer ${session.jwtToken}")
            .header("x-api-key", session.apiKey)
            .header("x-client-code", session.clientCode)
            .header("x-feed-token", session.feedToken)
            .build()

        angelWebSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _feedStatus.value = "ANGEL SMARTSTREAM WSS"
                val subMsg = JSONObject().apply {
                    put("correlationID", "agenttrade_nse_1")
                    put("action", 1)
                    put("params", JSONObject().apply {
                        put("mode", 2) // Quote mode
                        put("tokenList", JSONArray().put(
                            JSONObject().apply {
                                put("exchangeType", 1) // NSE CM
                                put("tokens", JSONArray(NseWatchlist.instruments.map { it.angelToken }))
                            }
                        ))
                    })
                }.toString()
                webSocket.send(subMsg)

                heartbeatJob?.cancel()
                heartbeatJob = scope.launch {
                    while (isActive) {
                        delay(15_000L)
                        webSocket.send("ping")
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                parseSmartStreamBinary(bytes.toByteArray())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "SmartStream WSS failure (${response?.code}): ${t.message}")
                heartbeatJob?.cancel()
                angelWebSocket = null
                _feedStatus.value = "ANGEL SMARTAPI REST"
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
                angelWebSocket = null
            }
        })
    }

    private fun parseSmartStreamBinary(packet: ByteArray) {
        if (packet.size < 51) return
        try {
            val tokenBytes = packet.copyOfRange(2, 27)
            val nullIdx = tokenBytes.indexOf(0.toByte())
            val token = String(tokenBytes, 0, if (nullIdx >= 0) nullIdx else tokenBytes.size).trim()
            val inst = NseWatchlist.byToken(token) ?: return

            val buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
            val exchTs = buf.getLong(35)
            val ltpPaise = buf.getLong(43)
            val ltp = ltpPaise / 100.0
            if (ltp <= 0.0) return

            val vol = if (packet.size >= 75) buf.getLong(67).toDouble() else 0.0
            val close = if (packet.size >= 123) buf.getLong(115) / 100.0 else ltp
            val chg = if (close > 0) ((ltp - close) / close) * 100.0 else 0.0

            _feedLatencyMs.value = maxOf(1L, System.currentTimeMillis() - exchTs).coerceAtMost(5000L)
            emitTickSafely(
                LiveTick(
                    symbol = inst.tradingSymbol,
                    displaySymbol = inst.displaySymbol,
                    exchange = "NSE",
                    token = token,
                    ltp = ltp,
                    prevClose = close,
                    changePercent = chg,
                    volume = vol,
                    timestamp = System.currentTimeMillis(),
                    bid = ltp,
                    ask = ltp,
                    spreadBps = 0.0,
                    source = "ANGEL SMARTSTREAM",
                    isSyntheticSpread = false
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "Binary packet parse skip: ${e.message}")
        }
    }

    private fun emitTickSafely(tick: LiveTick) {
        val accepted = _tickStream.tryEmit(tick)
        if (!accepted) {
            bufferDrops.incrementAndGet()
        }
        rateLimiter.updateBufferStats(
            bufferDepth = _tickStream.subscriptionCount.value,
            dropCount = bufferDrops.get()
        )
    }
}
