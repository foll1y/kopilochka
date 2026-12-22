package com.kopilochka.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

data class MarketTetherRates(
    val usd: BigDecimal?,
    val rub: BigDecimal?,
    val vnd: BigDecimal?
)

interface ExchangeRateApi {
    suspend fun fetchBybitP2pUsdtVnd(): BigDecimal?
    suspend fun fetchHtxP2pUsdtRub(): BigDecimal?
    suspend fun fetchCoinGeckoTether(): MarketTetherRates?
    suspend fun fetchOpenErApiUsd(): MarketTetherRates?
    suspend fun fetchBinanceSpotTickers(symbols: List<String>): Map<String, BigDecimal>
    suspend fun fetchBybitSpotTickers(symbols: List<String>): Map<String, BigDecimal>
    suspend fun fetchCoinGeckoSpotTickers(symbols: List<String>): Map<String, BigDecimal>
    suspend fun fetchSingleCryptoUsdtPrice(symbol: String): BigDecimal?
}

@Singleton
class ExchangeRateApiClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) : ExchangeRateApi {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val userAgent = "Mozilla/5.0 (Linux; Android 15) Kopilochka/1.0"

    @Serializable
    private data class BybitP2pRequest(
        val tokenId: String = "USDT",
        val currencyId: String = "VND",
        val payment: List<String> = emptyList(),
        val side: String = "0",
        val size: String = "10",
        val page: String = "1",
        val amount: String = ""
    )

    @Serializable
    private data class BybitP2pResponse(
        @SerialName("ret_code") val retCode: Int = -1,
        val result: BybitP2pResult? = null
    )

    @Serializable
    private data class BybitP2pResult(
        val items: List<BybitP2pItem> = emptyList()
    )

    @Serializable
    private data class BybitP2pItem(
        val price: String? = null
    )

    override suspend fun fetchBybitP2pUsdtVnd(): BigDecimal? = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(BybitP2pRequest.serializer(), BybitP2pRequest())
            val request = Request.Builder()
                .url("https://api2.bybit.com/fiat/otc/item/online")
                .header("User-Agent", userAgent)
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val parsed = json.decodeFromString(BybitP2pResponse.serializer(), body)
                if (parsed.retCode != 0) return@use null
                val prices = parsed.result?.items.orEmpty()
                    .mapNotNull { it.price?.let { p -> runCatching { BigDecimal(p) }.getOrNull() } }
                    .filter { it > BigDecimal.ZERO }
                median(prices)
            }
        }.getOrNull()
    }

    override suspend fun fetchHtxP2pUsdtRub(): BigDecimal? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://www.htx.com/-/x/otc/v1/data/trade-market" +
                "?coinId=2&currency=11&tradeType=sell&currPage=1&payMethod=0" +
                "&acceptOrder=-1&country=&blockType=general&online=1&range=0&amount=&onlyTradable=false"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val root = json.parseToJsonElement(body).jsonObject
                val data = root["data"] as? JsonArray ?: return@use null
                val prices = data.take(10)
                    .mapNotNull { el ->
                        val raw = (el as? JsonObject)?.get("price")?.jsonPrimitive?.content
                        raw?.let { runCatching { BigDecimal(it) }.getOrNull() }
                    }
                    .filter { it > BigDecimal.ZERO }
                median(prices)
            }
        }.getOrNull()
    }

    override suspend fun fetchCoinGeckoTether(): MarketTetherRates? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://api.coingecko.com/api/v3/simple/price?ids=tether&vs_currencies=usd,rub,vnd")
                .header("User-Agent", userAgent)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val tether = json.parseToJsonElement(body).jsonObject["tether"]?.jsonObject ?: return@use null
                MarketTetherRates(
                    usd = tether["usd"]?.jsonPrimitive?.doubleOrNull?.let { BigDecimal.valueOf(it) },
                    rub = tether["rub"]?.jsonPrimitive?.doubleOrNull?.let { BigDecimal.valueOf(it) },
                    vnd = tether["vnd"]?.jsonPrimitive?.doubleOrNull?.let { BigDecimal.valueOf(it) }
                )
            }
        }.getOrNull()
    }

    override suspend fun fetchOpenErApiUsd(): MarketTetherRates? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://open.er-api.com/v6/latest/USD")
                .header("User-Agent", userAgent)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val rates = json.parseToJsonElement(body).jsonObject["rates"]?.jsonObject ?: return@use null
                MarketTetherRates(
                    usd = BigDecimal.ONE,
                    rub = rates["RUB"]?.jsonPrimitive?.doubleOrNull?.let { BigDecimal.valueOf(it) },
                    vnd = rates["VND"]?.jsonPrimitive?.doubleOrNull?.let { BigDecimal.valueOf(it) }
                )
            }
        }.getOrNull()
    }

    override suspend fun fetchBinanceSpotTickers(symbols: List<String>): Map<String, BigDecimal> = withContext(Dispatchers.IO) {
        if (symbols.isEmpty()) return@withContext emptyMap()
        val pairs = symbols.map { "${it.uppercase()}USDT" }
        val encoded = URLEncoder.encode(
            pairs.joinToString(prefix = "[", postfix = "]") { "\"$it\"" },
            "UTF-8"
        )
        // data-api.binance.vision avoids geo-blocks affecting api.binance.com on some mobile networks
        val endpoints = listOf(
            "https://data-api.binance.vision/api/v3/ticker/price?symbols=$encoded",
            "https://api.binance.com/api/v3/ticker/price?symbols=$encoded"
        )
        for (url in endpoints) {
            val result = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .get()
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use emptyMap()
                    val body = response.body?.string() ?: return@use emptyMap()
                    val arr = json.parseToJsonElement(body).jsonArray
                    buildMap {
                        for (item in arr) {
                            val obj = item as? JsonObject ?: continue
                            val symbol = obj["symbol"]?.jsonPrimitive?.content ?: continue
                            val priceStr = obj["price"]?.jsonPrimitive?.content ?: continue
                            val price = runCatching { BigDecimal(priceStr) }.getOrNull() ?: continue
                            if (symbol.endsWith("USDT") && price > BigDecimal.ZERO) {
                                put(symbol.removeSuffix("USDT"), price)
                            }
                        }
                    }
                }
            }.getOrDefault(emptyMap())
            if (result.isNotEmpty()) return@withContext result
        }
        emptyMap()
    }

    override suspend fun fetchBybitSpotTickers(symbols: List<String>): Map<String, BigDecimal> = withContext(Dispatchers.IO) {
        if (symbols.isEmpty()) return@withContext emptyMap()
        val wantedPairs = symbols.map { "${it.uppercase()}USDT" }.toSet()
        runCatching {
            val request = Request.Builder()
                .url("https://api.bybit.com/v5/market/tickers?category=spot")
                .header("User-Agent", userAgent)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyMap()
                val body = response.body?.string() ?: return@use emptyMap()
                val list = json.parseToJsonElement(body).jsonObject["result"]
                    ?.jsonObject?.get("list")?.jsonArray ?: return@use emptyMap()
                buildMap {
                    for (item in list) {
                        val obj = item as? JsonObject ?: continue
                        val symbol = obj["symbol"]?.jsonPrimitive?.content ?: continue
                        if (symbol !in wantedPairs) continue
                        val priceStr = obj["lastPrice"]?.jsonPrimitive?.content ?: continue
                        val price = runCatching { BigDecimal(priceStr) }.getOrNull() ?: continue
                        if (price > BigDecimal.ZERO) {
                            put(symbol.removeSuffix("USDT"), price)
                        }
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    override suspend fun fetchCoinGeckoSpotTickers(symbols: List<String>): Map<String, BigDecimal> = withContext(Dispatchers.IO) {
        val idBySymbol = mapOf(
            "BTC" to "bitcoin",
            "ETH" to "ethereum",
            "SOL" to "solana",
            "TON" to "the-open-network",
            "BNB" to "binancecoin",
            "USDC" to "usd-coin",
            "TRX" to "tron",
            "XRP" to "ripple"
        )
        val requested = symbols.map { it.uppercase() }.filter { it in idBySymbol }
        if (requested.isEmpty()) return@withContext emptyMap()
        val idsParam = requested.joinToString(",") { idBySymbol.getValue(it) }
        runCatching {
            val request = Request.Builder()
                .url("https://api.coingecko.com/api/v3/simple/price?ids=$idsParam&vs_currencies=usd")
                .header("User-Agent", userAgent)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyMap()
                val body = response.body?.string() ?: return@use emptyMap()
                val root = json.parseToJsonElement(body).jsonObject
                buildMap {
                    for (sym in requested) {
                        val cgId = idBySymbol.getValue(sym)
                        val usd = root[cgId]?.jsonObject?.get("usd")?.jsonPrimitive?.doubleOrNull ?: continue
                        if (usd > 0.0) put(sym, BigDecimal.valueOf(usd))
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    override suspend fun fetchSingleCryptoUsdtPrice(symbol: String): BigDecimal? = withContext(Dispatchers.IO) {
        val pair = "${symbol.uppercase()}USDT"
        // 1. Binance Vision public mirror
        for (url in listOf(
            "https://data-api.binance.vision/api/v3/ticker/price?symbol=$pair",
            "https://api.binance.com/api/v3/ticker/price?symbol=$pair"
        )) {
            val price = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .get()
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body?.string() ?: return@use null
                    val priceStr = json.parseToJsonElement(body).jsonObject["price"]?.jsonPrimitive?.content
                    priceStr?.let { runCatching { BigDecimal(it) }.getOrNull() }?.takeIf { it > BigDecimal.ZERO }
                }
            }.getOrNull()
            if (price != null) return@withContext price
        }

        // 2. Fallback to Bybit public ticker
        runCatching {
            val request = Request.Builder()
                .url("https://api.bybit.com/v5/market/tickers?category=spot&symbol=$pair")
                .header("User-Agent", userAgent)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val list = json.parseToJsonElement(body).jsonObject["result"]
                    ?.jsonObject?.get("list")?.jsonArray
                val priceStr = (list?.firstOrNull() as? JsonObject)?.get("lastPrice")?.jsonPrimitive?.content
                priceStr?.let { runCatching { BigDecimal(it) }.getOrNull() }?.takeIf { it > BigDecimal.ZERO }
            }
        }.getOrNull()
    }

    companion object {
        fun median(values: List<BigDecimal>): BigDecimal? {
            if (values.isEmpty()) return null
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) {
                sorted[mid]
            } else {
                sorted[mid - 1].add(sorted[mid])
                    .divide(BigDecimal(2), 6, RoundingMode.HALF_UP)
            }
        }
    }
}
