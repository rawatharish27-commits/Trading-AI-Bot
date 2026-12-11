package com.example

import com.example.broker.AccountFunds
import com.example.broker.ApiRateBucket
import com.example.broker.BrokerPosition
import com.example.broker.HistoricalCandle
import com.example.broker.LiveTick
import com.example.broker.RateLimitTelemetry
import com.example.broker.RateLimiter
import com.example.broker.TotpGenerator
import com.example.data.AgentEngine
import com.example.data.RiskConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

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
    fun agent_engine_avoids_duplicate_spam_and_tracks_broker_positions() = runTest {
        val engine = AgentEngine()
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
        val gates = setOf(
            "signal-checker", "data-freshness", "duplicate-guard", "session-gate",
            "news-gate", "spread-gate", "schema-check", "sanity-bounds",
            "conflict-resolver", "replay-tester", "explain-agent", "reject-logger"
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
            enabledGates = gates,
            manualOrderRequest = "RELIANCE" to "BUY",
            livePositions = positions
        )

        assertEquals("RELIANCE", snap1.activeSymbol)
        assertTrue(snap1.strategySpec.emaFast > snap1.strategySpec.emaSlow)
        assertEquals(40, snap1.unitTests.count { it.passed })
        assertTrue(snap1.stats.accuracyLevel > 55.0)
        assertEquals(1, snap1.paperOrders.size)

        // Running 5 subsequent automated ticks on the exact same candle & LTP should NOT flood duplicate-guard rejections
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
                enabledGates = gates,
                livePositions = positions
            )
        }

        assertEquals(0, latestSnap.stats.funnelRejected)
        assertEquals(1, latestSnap.stats.signalsChecked)

        val inspected = engine.inspectAgent(phaseIndex = 2, agentIndex = 11, snapshot = latestSnap, ticks = ticks)
        assertEquals("edge-ranker", inspected.agentName)
        assertTrue(inspected.liveInput.contains("EMA9="))
    }
}
