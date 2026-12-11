package com.example.broker

enum class BrokerType(val displayName: String, val defaultEndpoint: String) {
    ANGEL_ONE("Angel One SmartAPI", "https://apiconnect.angelone.in"),
    ZERODHA_KITE("Zerodha Kite", "https://api.kite.trade"),
    UPSTOX("Upstox v2", "https://api.upstox.com/v2"),
    ALPACA("Alpaca Markets", "https://paper-api.alpaca.markets"),
    BINANCE("Binance Spot", "https://api.binance.com"),
    CUSTOM("Custom REST Broker", "")
}

enum class ApiRateBucket(val label: String, val maxPerSec: Int, val burstCapacity: Int) {
    AUTH("Auth (1/s)", 1, 2),
    QUOTE("Quote (1/s)", 1, 3),
    CANDLE("Candle (3/s)", 3, 6),
    ORDER("Order/RMS (10/s)", 10, 15)
}

data class NseInstrument(
    val displaySymbol: String,
    val tradingSymbol: String,
    val angelToken: String,
    val exchange: String,
    val yahooSymbol: String,
    val lotSize: Int = 1,
    val isIndex: Boolean = false
)

object NseWatchlist {
    val instruments = listOf(
        NseInstrument("NIFTY 50", "Nifty 50", "99926000", "NSE", "^NSEI", lotSize = 75, isIndex = true),
        NseInstrument("BANKNIFTY", "Nifty Bank", "99926009", "NSE", "^NSEBANK", lotSize = 30, isIndex = true),
        NseInstrument("RELIANCE", "RELIANCE-EQ", "2885", "NSE", "RELIANCE.NS", lotSize = 1),
        NseInstrument("TCS", "TCS-EQ", "11536", "NSE", "TCS.NS", lotSize = 1),
        NseInstrument("HDFCBANK", "HDFCBANK-EQ", "1333", "NSE", "HDFCBANK.NS", lotSize = 1),
        NseInstrument("INFY", "INFY-EQ", "1594", "NSE", "INFY.NS", lotSize = 1),
        NseInstrument("ICICIBANK", "ICICIBANK-EQ", "4963", "NSE", "ICICIBANK.NS", lotSize = 1),
        NseInstrument("SBIN", "SBIN-EQ", "3045", "NSE", "SBIN.NS", lotSize = 1)
    )

    fun byDisplaySymbol(sym: String): NseInstrument? = instruments.find { it.displaySymbol == sym }
    fun byToken(token: String): NseInstrument? = instruments.find { it.angelToken == token }
}

data class AngelOneSession(
    val clientCode: String,
    val apiKey: String,
    val jwtToken: String,
    val refreshToken: String,
    val feedToken: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class BrokerCredentials(
    val brokerType: BrokerType = BrokerType.ANGEL_ONE,
    val brokerName: String = "Angel One SmartAPI",
    val clientId: String = "",
    val apiKey: String = "",
    val apiSecret: String = "",
    val pin: String = "",
    val totpKey: String = "",
    val customEndpoint: String = ""
)

data class BrokerProfile(
    val userId: String = "—",
    val userName: String = "Not Connected",
    val email: String = "—",
    val broker: String = "No Broker Linked",
    val exchanges: List<String> = emptyList(),
    val products: List<String> = emptyList(),
    val isAuthenticated: Boolean = false,
    val lastSyncTime: String = "Never",
    val lastApiMessage: String = ""
)

data class AccountFunds(
    val availableCash: Double = 0.0,
    val utilizedMargin: Double = 0.0,
    val totalCollateral: Double = 0.0,
    val netEquity: Double = 0.0,
    val m2mUnrealized: Double = 0.0,
    val currency: String = "INR"
)

data class BrokerPosition(
    val tradingSymbol: String,
    val exchange: String,
    val productType: String,
    val netQty: Int,
    val avgPrice: Double,
    val ltp: Double,
    val pnl: Double
)

data class LiveTick(
    val symbol: String,
    val displaySymbol: String,
    val exchange: String = "NSE",
    val token: String = "",
    val ltp: Double,
    val prevClose: Double = ltp,
    val changePercent: Double,
    val volume: Double,
    val timestamp: Long,
    val bid: Double,
    val ask: Double,
    val spreadBps: Double,
    val source: String = "NSE",
    val isSyntheticSpread: Boolean = false
)

data class HistoricalCandle(
    val timestamp: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

data class BrokerOrderResult(
    val success: Boolean,
    val brokerOrderId: String,
    val message: String
)

data class BucketStatus(
    val label: String,
    val available: Int,
    val capacity: Int,
    val maxPerSec: Int,
    val requestsServed: Int,
    val throttled: Int
)

data class RateLimitTelemetry(
    val availableTokens: Int = 15,
    val burstCapacity: Int = 15,
    val maxPerSecond: Int = 10,
    val queuedRequests: Int = 0,
    val throttledCount: Int = 0,
    val backoffEvents: Int = 0,
    val bufferDropCount: Int = 0,
    val tickBufferDepth: Int = 0,
    val buckets: List<BucketStatus> = emptyList()
)
