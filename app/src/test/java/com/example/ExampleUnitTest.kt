package com.example

import com.example.broker.AccountFunds
import com.example.broker.ApiRateBucket
import com.example.broker.BrokerPosition
import com.example.broker.HistoricalCandle
import com.example.broker.LiveBrokerRepository
import com.example.broker.LiveTick
import com.example.broker.MarketFeedClient
import com.example.broker.RateLimitTelemetry
import com.example.broker.RateLimiter
import com.example.broker.TotpGenerator
import com.example.data.AgentEngine
import com.example.data.RiskConfig
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExampleUnitTest {

    private val allGates = setOf(
        "signal-checker", "data-freshness", "duplicate-guard", "session-gate",
        "news-gate", "spread-gate", "schema-check", "sanity-bounds",
        "conflict-resolver", "replay-tester", "explain-agent", "reject-logger"
    )

    @Test
    fun totp_generator_handles_rfc6238_and_direct_6_digit_otp() {
        val generated = TotpGenerator.generateTotp("JBSWY3DPEHPK3PXP", timeMillis = 1700000000000L)
        assertEquals(6, generated.length)
        assertTrue(generated.all { it.isDigit() })
        assertEquals("482910", TotpGenerator.resolveOtp("482910"))
    }

    @Test
    fun rate_limiter_tracks_per_endpoint_buckets_and_429_backoff() = runTest {
        val limiter = RateLimiter()
        limiter.acquireToken(ApiRateBucket.AUTH)
        limiter.acquireToken(ApiRateBucket.QUOTE)
        limiter.reportRateLimitHit(ApiRateBucket.CANDLE, retryAttempt = 1)

        val snap = limiter.telemetry.value
        assertEquals(4, snap.buckets.size)
        assertEquals(1, snap.backoffEvents)
        val authBucket = snap.buckets.first { it.label == ApiRateBucket.AUTH.label }
        assertEquals(1, authBucket.requestsServed)
        val candleBucket = snap.buckets.first { it.label == ApiRateBucket.CANDLE.label }
        assertEquals(0, candleBucket.available)
    }

    @Test
    fun angel_one_rest_profile_rms_positions_quote_and_candle_parsers_work() {
        val profileJson = """
            {
              "status": true,
              "message": "SUCCESS",
              "data": {
                "clientcode": "A123456",
                "name": "HARISH RAWAT",
                "email": "rawatharish27@gmail.com",
                "exchanges": ["NSE", "NFO", "BSE"],
                "products": ["INTRADAY", "DELIVERY"]
              }
            }
        """.trimIndent()
        val profile = LiveBrokerRepository.parseAngelOneProfile(profileJson, "FALLBACK", "10:15:00")
        assertTrue(profile.isAuthenticated)
        assertEquals("A123456", profile.userId)
        assertEquals("HARISH RAWAT", profile.userName)
        assertEquals(listOf("NSE", "NFO", "BSE"), profile.exchanges)

        val rmsJson = """
            {
              "status": true,
              "data": {
                "net": "250000.50",
                "availablecash": "0.00",
                "availablelimitmargin": "250000.50",
                "utiliseddebits": "12500.00",
                "collateral": "50000.00",
                "m2munrealized": "1840.25"
              }
            }
        """.trimIndent()
        val funds = LiveBrokerRepository.parseAngelOneFunds(rmsJson)
        assertNotNull(funds)
        assertEquals(250000.50, funds!!.netEquity, 0.01)
        assertEquals(250000.50, funds.availableCash, 0.01)
        assertEquals(1840.25, funds.m2mUnrealized, 0.01)

        val posJson = """
            {
              "status": true,
              "data": [
                {
                  "tradingsymbol": "RELIANCE-EQ",
                  "exchange": "NSE",
                  "producttype": "INTRADAY",
                  "netqty": "10",
                  "totalbuyavgprice": "2950.00",
                  "ltp": "2985.50",
                  "pnl": "355.00"
                }
              ]
            }
        """.trimIndent()
        val positions = LiveBrokerRepository.parseAngelOnePositions(posJson)
        assertEquals(1, positions.size)
        assertEquals("RELIANCE-EQ", positions.first().tradingSymbol)
        assertEquals(10, positions.first().netQty)
        assertEquals(355.0, positions.first().pnl, 0.01)

        val quoteJson = """
            {
              "status": true,
              "data": {
                "fetched": [
                  {
                    "symbolToken": "2885",
                    "ltp": 3000.0,
                    "close": 2970.0,
                    "tradeVolume": 450000,
                    "depth": {
                      "buy": [{"price": 2999.5, "quantity": 100}],
                      "sell": [{"price": 3000.5, "quantity": 120}]
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val quotes = MarketFeedClient.parseAngelOneQuoteResponse(quoteJson, nowMs = 1700000000000L)
        assertEquals(1, quotes.size)
        assertEquals("RELIANCE", quotes.first().displaySymbol)
        assertFalse(quotes.first().isSyntheticSpread)
        assertTrue(quotes.first().spreadBps > 3.0)

        val candleJson = """
            {
              "status": true,
              "data": [
                ["2026-12-11T09:15:00+05:30", 2970.0, 2985.0, 2965.0, 2980.0, 125000],
                ["2026-12-11T09:30:00+05:30", 2980.0, 2995.0, 2978.0, 2992.0, 98000]
              ]
            }
        """.trimIndent()
        val candles = MarketFeedClient.parseAngelOneCandlesResponse(candleJson)
        assertEquals(2, candles.size)
        assertEquals(2992.0, candles.last().close, 0.01)
    }

    @Test
    fun angel_one_smartstream_mode3_binary_packet_decodes_ltp_and_depth() {
        val client = MarketFeedClient(OkHttpClient(), RateLimiter())
        val packet = ByteArray(379)
        val buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        packet[0] = 3 // Mode 3 Snap Quote
        packet[1] = 1 // NSE CM
        "2885".toByteArray().copyInto(packet, destinationOffset = 2)
        buf.putLong(35, System.currentTimeMillis() - 25L) // exchange_timestamp
        buf.putLong(43, 302650L) // LTP = 3026.50 in paise
        buf.putLong(67, 850_000L) // volume
        buf.putLong(115, 299000L) // close = 2990.00 in paise
        buf.putLong(147 + 10, 302600L) // best buy = 3026.00
        buf.putLong(247 + 10, 302700L) // best sell = 3027.00

        val tick = client.parseSmartStreamBinaryPacket(packet)
        assertNotNull(tick)
        assertEquals("RELIANCE", tick!!.displaySymbol)
        assertEquals(3026.50, tick.ltp, 0.01)
        assertEquals(3026.00, tick.bid, 0.01)
        assertEquals(3027.00, tick.ask, 0.01)
        assertFalse(tick.isSyntheticSpread)
        assertTrue(tick.spreadBps > 3.0)
    }

    @Test
    fun all_96_ai_agents_and_12_risk_limits_execute_and_enforce_systematically() = runTest {
        val engine = AgentEngine()
        assertEquals(8, engine.agentGroups.size)
        assertEquals(96, engine.agentGroups.sumOf { it.agentNames.size })

        val now = System.currentTimeMillis()
        val candles = (0 until 45).map { idx ->
            val pullback = if (idx % 4 == 2) -5.0 else 0.0
            val base = 2850.0 + idx * 3.5 + pullback
            HistoricalCandle(
                timestamp = now - (45 - idx) * 900_000L,
                open = base - 2.0,
                high = base + 6.0,
                low = base - 3.5,
                close = base,
                volume = 120_000.0 + idx * 500
            )
        }
        val ticks = mapOf(
            "RELIANCE" to LiveTick(
                symbol = "RELIANCE-EQ",
                displaySymbol = "RELIANCE",
                exchange = "NSE",
                token = "2885",
                ltp = 3026.0,
                prevClose = 2940.0,
                changePercent = 2.92,
                volume = 1_500_000.0,
                timestamp = now,
                bid = 3025.5,
                ask = 3026.5,
                spreadBps = 3.3,
                source = "ANGEL SMARTSTREAM"
            )
        )
        val positions = listOf(
            BrokerPosition("RELIANCE-EQ", "NSE", "INTRADAY", netQty = 5, avgPrice = 3010.0, ltp = 3026.0, pnl = 80.0)
        )

        val snap1 = engine.processCycle(
            selectedSymbol = "RELIANCE",
            ticks = ticks,
            candlesBySymbol = mapOf("RELIANCE" to candles),
            riskConfig = RiskConfig(),
            killSwitchArmed = true,
            goLiveApproved = false,
            isBrokerAuthenticated = true,
            funds = AccountFunds(availableCash = 150_000.0, netEquity = 150_000.0, m2mUnrealized = 80.0, currency = "INR"),
            feedStatus = "ANGEL SMARTSTREAM WSS",
            feedLatencyMs = 45L,
            rateTelemetry = RateLimitTelemetry(),
            enabledGates = allGates,
            manualOrderRequest = "RELIANCE" to "BUY",
            livePositions = positions
        )

        assertEquals("RELIANCE", snap1.activeSymbol)
        assertEquals(40, snap1.unitTests.count { it.passed })
        assertEquals(12, snap1.validationGates.size)
        assertEquals(12, snap1.riskLimits.size)
        assertTrue(snap1.stats.accuracyLevel > 55.0)
        assertEquals(1, snap1.paperOrders.size)

        // Verify ALL 96 individual agents executed cleanly in this cycle & inspect cleanly
        val executions = engine.getLastAgentExecutions()
        assertEquals(96, executions.size)
        assertEquals(96, snap1.stats.agentRuns)
        for (id in 1..96) {
            val exec = executions[id]
            assertNotNull("Agent #$id did not execute", exec)
            assertTrue("Agent #$id missing input", exec!!.inputSummary.isNotBlank())
            assertTrue("Agent #$id missing output", exec.outputSummary.isNotBlank())
            assertTrue("Agent #$id invalid timing", exec.executionTimeUs > 0L)
        }

        for (phaseIdx in 0 until 8) {
            for (agentIdx in 0 until 12) {
                val inspected = engine.inspectAgent(phaseIdx, agentIdx, snap1, ticks)
                assertEquals(phaseIdx * 12 + agentIdx + 1, inspected.agentId)
                assertTrue(inspected.liveInput.isNotBlank())
                assertTrue(inspected.liveOutput.isNotBlank())
            }
        }

        // Verify 5 repeated cycles do not flood duplicate-guard rejections
        var latestSnap = snap1
        repeat(5) {
            latestSnap = engine.processCycle(
                selectedSymbol = "RELIANCE",
                ticks = ticks,
                candlesBySymbol = mapOf("RELIANCE" to candles),
                riskConfig = RiskConfig(),
                killSwitchArmed = true,
                goLiveApproved = false,
                isBrokerAuthenticated = true,
                funds = AccountFunds(availableCash = 150_000.0, netEquity = 150_000.0, m2mUnrealized = 80.0, currency = "INR"),
                feedStatus = "ANGEL SMARTSTREAM WSS",
                feedLatencyMs = 45L,
                rateTelemetry = RateLimitTelemetry(),
                enabledGates = allGates,
                livePositions = positions
            )
        }
        assertEquals(0, latestSnap.stats.funnelRejected)
        assertEquals(1, latestSnap.stats.signalsChecked)

        // Verify Daily Drawdown Stop actively blocks new orders when MTM loss breaches -3.5%
        val ddSnap = engine.processCycle(
            selectedSymbol = "RELIANCE",
            ticks = ticks,
            candlesBySymbol = mapOf("RELIANCE" to candles),
            riskConfig = RiskConfig(dailyDrawdownStopPct = 3.5),
            killSwitchArmed = true,
            goLiveApproved = false,
            isBrokerAuthenticated = true,
            funds = AccountFunds(availableCash = 100_000.0, netEquity = 100_000.0, m2mUnrealized = -5000.0, currency = "INR"),
            feedStatus = "ANGEL SMARTSTREAM WSS",
            feedLatencyMs = 45L,
            rateTelemetry = RateLimitTelemetry(),
            enabledGates = allGates,
            manualOrderRequest = "RELIANCE" to "BUY",
            livePositions = positions
        )
        assertEquals("BLOCKED", ddSnap.riskLimits[1].status)
        assertEquals(1, ddSnap.stats.stoppedAtRiskRing)
        assertEquals(1, ddSnap.paperOrders.size) // No second order allowed
    }
}
