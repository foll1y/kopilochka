package com.kopilochka.app.data.repository

import com.kopilochka.app.data.local.dao.ExchangeRateDao
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.preferences.UserPreferencesSource
import com.kopilochka.app.data.remote.ExchangeRateApi
import com.kopilochka.app.data.remote.MarketTetherRates
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.currency.RateSnapshot
import com.kopilochka.app.domain.model.FiatRateSource
import com.kopilochka.app.domain.model.UsdtUsdMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import javax.inject.Singleton

data class RateRefreshResult(
    val updatedCount: Int,
    val vndSourceUsed: String,
    val rubSourceUsed: String,
    val errors: List<String>
)

@Singleton
class ExchangeRateRepository @Inject constructor(
    private val exchangeRateDao: ExchangeRateDao,
    private val apiClient: ExchangeRateApi,
    private val prefsRepo: UserPreferencesSource
) {
    private val trackedSpotSymbols = listOf("BTC", "ETH", "SOL", "TON", "BNB", "USDC", "TRX", "XRP")

    val ratesFlow: Flow<List<ExchangeRateEntity>> = exchangeRateDao.observeAll()

    val ratesMapFlow: Flow<Map<String, ExchangeRateEntity>> = ratesFlow.map { list ->
        list.associateBy { it.currencyCode.uppercase() }
    }

    suspend fun getRatesMap(): Map<String, ExchangeRateEntity> {
        return exchangeRateDao.getAll().associateBy { it.currencyCode.uppercase() }
    }

    suspend fun refreshAllRates(): RateRefreshResult = coroutineScope {
        val prefs = prefsRepo.current()
        val now = System.currentTimeMillis()
        val toSave = mutableListOf<ExchangeRateEntity>()
        val errors = mutableListOf<String>()

        // Always anchor USDT = 1
        toSave += ExchangeRateEntity("USDT", BigDecimal.ONE, BigDecimal.ONE, "ANCHOR", now)

        // Thread-safe market fallback loader that caches failures too (at most 1 attempt per refresh)
        val marketMutex = Mutex()
        var marketLoaded = false
        var cachedMarket: MarketTetherRates? = null
        suspend fun loadMarket(): MarketTetherRates? = marketMutex.withLock {
            if (!marketLoaded) {
                cachedMarket = apiClient.fetchCoinGeckoTether() ?: apiClient.fetchOpenErApiUsd()
                marketLoaded = true
            }
            cachedMarket
        }

        val usdDeferred = async {
            when (prefs.usdtUsdMode) {
                UsdtUsdMode.FIXED_ONE -> BigDecimal.ONE to "FIXED_1:1"
                UsdtUsdMode.MARKET -> {
                    val marketUsd = loadMarket()?.usd
                    if (marketUsd != null && marketUsd > BigDecimal.ZERO) {
                        marketUsd to "COINGECKO"
                    } else {
                        BigDecimal.ONE to "FALLBACK_1:1"
                    }
                }
            }
        }

        val vndDeferred = async {
            val localErrors = mutableListOf<String>()
            val pair: Pair<BigDecimal, String>? = when (prefs.vndRateSource) {
                FiatRateSource.MANUAL -> prefs.manualUsdtToVnd.takeIf { it > BigDecimal.ZERO }?.let { it to "MANUAL" }
                FiatRateSource.P2P -> {
                    val p2p = apiClient.fetchBybitP2pUsdtVnd()
                    if (p2p != null) {
                        applySpread(p2p, prefs.vndSpreadPercent) to "BYBIT_P2P"
                    } else {
                        localErrors += "Bybit P2P VND недоступен"
                        loadMarket()?.vnd?.let { applySpread(it, prefs.vndSpreadPercent) to "MARKET_FALLBACK" }
                    }
                }
                FiatRateSource.MARKET -> {
                    val market = loadMarket()?.vnd
                    if (market != null) {
                        applySpread(market, prefs.vndSpreadPercent) to "MARKET"
                    } else {
                        localErrors += "Рыночный курс VND недоступен"
                        null
                    }
                }
            }
            pair to localErrors
        }

        val rubDeferred = async {
            val localErrors = mutableListOf<String>()
            val pair: Pair<BigDecimal, String>? = when (prefs.rubRateSource) {
                FiatRateSource.MANUAL -> prefs.manualUsdtToRub.takeIf { it > BigDecimal.ZERO }?.let { it to "MANUAL" }
                FiatRateSource.P2P -> {
                    val p2p = apiClient.fetchHtxP2pUsdtRub()
                    if (p2p != null) {
                        applySpread(p2p, prefs.rubSpreadPercent) to "HTX_P2P"
                    } else {
                        localErrors += "HTX P2P RUB недоступен"
                        loadMarket()?.rub?.let { applySpread(it, prefs.rubSpreadPercent) to "MARKET_FALLBACK" }
                    }
                }
                FiatRateSource.MARKET -> {
                    val market = loadMarket()?.rub
                    if (market != null) {
                        applySpread(market, prefs.rubSpreadPercent) to "MARKET"
                    } else {
                        localErrors += "Рыночный курс RUB недоступен"
                        null
                    }
                }
            }
            pair to localErrors
        }

        val spotsDeferred = async {
            val collectedSpots = linkedMapOf<String, Pair<BigDecimal, String>>()
            val binancePrices = apiClient.fetchBinanceSpotTickers(trackedSpotSymbols)
            binancePrices.forEach { (symbol, price) ->
                collectedSpots[symbol] = price to "BINANCE_SPOT"
            }

            val missingAfterBinance = trackedSpotSymbols.filter { it !in collectedSpots }
            if (missingAfterBinance.isNotEmpty()) {
                val bybitPrices = apiClient.fetchBybitSpotTickers(missingAfterBinance)
                bybitPrices.forEach { (symbol, price) ->
                    collectedSpots[symbol] = price to "BYBIT_SPOT"
                }
            }

            val missingAfterBybit = trackedSpotSymbols.filter { it !in collectedSpots }
            if (missingAfterBybit.isNotEmpty()) {
                val cgPrices = apiClient.fetchCoinGeckoSpotTickers(missingAfterBybit)
                cgPrices.forEach { (symbol, price) ->
                    collectedSpots[symbol] = price to "COINGECKO"
                }
            }
            collectedSpots
        }

        val (usdUnitsPerUsdt, usdSource) = usdDeferred.await()
        toSave += buildFiatEntity("USD", usdUnitsPerUsdt, usdSource, now)

        val (vndPair, vndErrors) = vndDeferred.await()
        errors += vndErrors
        var vndSourceUsed = "CACHED"
        if (vndPair != null) {
            toSave += buildFiatEntity("VND", vndPair.first, vndPair.second, now)
            vndSourceUsed = vndPair.second
        }

        val (rubPair, rubErrors) = rubDeferred.await()
        errors += rubErrors
        var rubSourceUsed = "CACHED"
        if (rubPair != null) {
            toSave += buildFiatEntity("RUB", rubPair.first, rubPair.second, now)
            rubSourceUsed = rubPair.second
        }

        val collectedSpots = spotsDeferred.await()
        if (collectedSpots.isEmpty()) {
            errors += "Спот-тикеры недоступны"
        } else {
            collectedSpots.forEach { (symbol, pair) ->
                toSave += buildCryptoEntity(symbol, pair.first, pair.second, now)
            }
        }

        exchangeRateDao.upsertAll(toSave)
        RateRefreshResult(
            updatedCount = toSave.size,
            vndSourceUsed = vndSourceUsed,
            rubSourceUsed = rubSourceUsed,
            errors = errors
        )
    }

    suspend fun applyManualOverrides() {
        val prefs = prefsRepo.current()
        val now = System.currentTimeMillis()
        val updates = mutableListOf<ExchangeRateEntity>()
        if (prefs.vndRateSource == FiatRateSource.MANUAL && prefs.manualUsdtToVnd > BigDecimal.ZERO) {
            updates += buildFiatEntity("VND", prefs.manualUsdtToVnd, "MANUAL", now)
        }
        if (prefs.rubRateSource == FiatRateSource.MANUAL && prefs.manualUsdtToRub > BigDecimal.ZERO) {
            updates += buildFiatEntity("RUB", prefs.manualUsdtToRub, "MANUAL", now)
        }
        if (prefs.usdtUsdMode == UsdtUsdMode.FIXED_ONE) {
            updates += buildFiatEntity("USD", BigDecimal.ONE, "FIXED_1:1", now)
        }
        if (updates.isNotEmpty()) {
            exchangeRateDao.upsertAll(updates)
        }
    }

    suspend fun buildRateSnapshotFor(currency: String, tryFetchUnknownCrypto: Boolean = true): RateSnapshot {
        val upper = currency.uppercase()
        val currentMap = getRatesMap().toMutableMap()
        if (upper !in setOf("USDT", "USD", "RUB", "VND") && !currentMap.containsKey(upper) && tryFetchUnknownCrypto) {
            val fetched = apiClient.fetchSingleCryptoUsdtPrice(upper)
            if (fetched != null && fetched > BigDecimal.ZERO) {
                val entity = buildCryptoEntity(upper, fetched, "SPOT_LOOKUP", System.currentTimeMillis())
                exchangeRateDao.upsert(entity)
                currentMap[upper] = entity
            }
        }
        return CurrencyConverter.snapshotFromMap(upper, currentMap)
    }

    private fun applySpread(rate: BigDecimal, spreadPercent: Double): BigDecimal {
        if (spreadPercent == 0.0) return rate
        val multiplier = BigDecimal.ONE.add(
            BigDecimal.valueOf(spreadPercent).divide(BigDecimal(100), 8, RoundingMode.HALF_UP)
        )
        return rate.multiply(multiplier).setScale(6, RoundingMode.HALF_UP)
    }

    private fun buildFiatEntity(
        code: String,
        unitsPerUsdt: BigDecimal,
        source: String,
        now: Long
    ): ExchangeRateEntity {
        val safeUnits = unitsPerUsdt.max(BigDecimal("0.000001"))
        val usdtPerUnit = BigDecimal.ONE.divide(safeUnits, 12, RoundingMode.HALF_UP)
        return ExchangeRateEntity(
            currencyCode = code,
            usdtPerUnit = usdtPerUnit,
            unitsPerUsdt = safeUnits.setScale(6, RoundingMode.HALF_UP),
            source = source,
            updatedAt = now
        )
    }

    private fun buildCryptoEntity(
        code: String,
        usdtPerUnit: BigDecimal,
        source: String,
        now: Long
    ): ExchangeRateEntity {
        val safe = usdtPerUnit.max(BigDecimal("0.00000001"))
        val unitsPerUsdt = BigDecimal.ONE.divide(safe, 12, RoundingMode.HALF_UP)
        return ExchangeRateEntity(
            currencyCode = code,
            usdtPerUnit = safe.setScale(12, RoundingMode.HALF_UP),
            unitsPerUsdt = unitsPerUsdt,
            source = source,
            updatedAt = now
        )
    }
}
