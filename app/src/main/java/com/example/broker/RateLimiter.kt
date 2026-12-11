package com.example.broker

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

/**
 * Enforces Angel One SmartAPI documented per-endpoint rate limits:
 * - AUTH (loginByPassword): 1 req/sec
 * - QUOTE (market/v1/quote): 1 req/sec conservative batching
 * - CANDLE (getCandleData): 3 req/sec
 * - ORDER/RMS (placeOrder/getRMS/getProfile): 10 req/sec
 * Plus HTTP 429 exponential backoff cooldown & SharedFlow backpressure telemetry.
 */
class RateLimiter {

    private class TokenBucket(val bucket: ApiRateBucket) {
        val tokens = AtomicInteger(bucket.burstCapacity)
        val served = AtomicInteger(0)
        val throttled = AtomicInteger(0)
        var lastRefillMs = System.currentTimeMillis()
        @Volatile
        var cooldownUntilMs = 0L

        @Synchronized
        fun refill() {
            val now = System.currentTimeMillis()
            val elapsedSec = (now - lastRefillMs) / 1000.0
            val add = (elapsedSec * bucket.maxPerSec).toInt()
            if (add > 0) {
                tokens.set(min(bucket.burstCapacity, tokens.get() + add))
                lastRefillMs = now
            }
        }
    }

    private val buckets = ConcurrentHashMap<ApiRateBucket, TokenBucket>().apply {
        ApiRateBucket.entries.forEach { put(it, TokenBucket(it)) }
    }

    private val queuedRequests = AtomicInteger(0)
    private val totalThrottled = AtomicInteger(0)
    private val backoffEvents = AtomicInteger(0)
    private val bufferDrops = AtomicInteger(0)
    private val tickDepth = AtomicInteger(0)

    private val _telemetry = MutableStateFlow(buildSnapshot())
    val telemetry: StateFlow<RateLimitTelemetry> = _telemetry.asStateFlow()

    suspend fun acquireToken(bucketType: ApiRateBucket = ApiRateBucket.ORDER) {
        val b = buckets[bucketType] ?: return
        queuedRequests.incrementAndGet()
        publish()
        try {
            while (true) {
                val now = System.currentTimeMillis()
                if (now < b.cooldownUntilMs) {
                    b.throttled.incrementAndGet()
                    totalThrottled.incrementAndGet()
                    publish()
                    delay((b.cooldownUntilMs - now).coerceAtMost(2000L))
                    continue
                }
                b.refill()
                val cur = b.tokens.get()
                if (cur > 0 && b.tokens.compareAndSet(cur, cur - 1)) {
                    b.served.incrementAndGet()
                    publish()
                    return
                }
                b.throttled.incrementAndGet()
                totalThrottled.incrementAndGet()
                publish()
                delay(if (bucketType.maxPerSec <= 1) 450L else 150L)
            }
        } finally {
            queuedRequests.decrementAndGet()
            publish()
        }
    }

    fun reportRateLimitHit(bucketType: ApiRateBucket, retryAttempt: Int = 1) {
        val b = buckets[bucketType] ?: return
        val backoffMs = (500L * (1 shl retryAttempt.coerceIn(0, 3))).coerceAtMost(4000L)
        b.cooldownUntilMs = System.currentTimeMillis() + backoffMs
        b.tokens.set(0)
        backoffEvents.incrementAndGet()
        publish()
    }

    fun updateBufferStats(bufferDepth: Int, dropCount: Int) {
        tickDepth.set(bufferDepth)
        bufferDrops.set(dropCount)
        publish()
    }

    private fun buildSnapshot(): RateLimitTelemetry {
        val orderBucket = buckets[ApiRateBucket.ORDER]
        val list = ApiRateBucket.entries.mapNotNull { key ->
            buckets[key]?.let { b ->
                BucketStatus(
                    label = key.label,
                    available = b.tokens.get(),
                    capacity = key.burstCapacity,
                    maxPerSec = key.maxPerSec,
                    requestsServed = b.served.get(),
                    throttled = b.throttled.get()
                )
            }
        }
        return RateLimitTelemetry(
            availableTokens = orderBucket?.tokens?.get() ?: 0,
            burstCapacity = ApiRateBucket.ORDER.burstCapacity,
            maxPerSecond = ApiRateBucket.ORDER.maxPerSec,
            queuedRequests = queuedRequests.get(),
            throttledCount = totalThrottled.get(),
            backoffEvents = backoffEvents.get(),
            bufferDropCount = bufferDrops.get(),
            tickBufferDepth = tickDepth.get(),
            buckets = list
        )
    }

    private fun publish() {
        _telemetry.value = buildSnapshot()
    }
}
