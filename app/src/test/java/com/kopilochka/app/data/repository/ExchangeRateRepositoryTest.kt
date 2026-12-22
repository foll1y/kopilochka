package com.kopilochka.app.data.repository

import com.kopilochka.app.data.preferences.UserPreferences
import com.kopilochka.app.domain.model.FiatRateSource
import com.kopilochka.app.domain.model.UsdtUsdMode
import com.kopilochka.app.testfakes.FakeExchangeRateApi
import com.kopilochka.app.testfakes.FakeUserPreferencesSource
import com.kopilochka.app.testfakes.InMemoryExchangeRateDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ExchangeRateRepositoryTest {

    @Test
    fun `refreshAllRates runs waterfall Binance then Bybit then CoinGecko and applies spread`() = runTest {
        val dao = InMemoryExchangeRateDao()
        val api = FakeExchangeRateApi().apply {
            bybitP2pVnd = BigDecimal("26000")
            htxP2pRub = BigDecimal("80")
            binanceSpots = mapOf("BTC" to BigDecimal("90000"), "ETH" to BigDecimal("3000"))
            bybitSpots = mapOf("SOL" to BigDecimal("180"))
            coinGeckoSpots = mapOf("TON" to BigDecimal("5.5"))
        }
        val prefs = FakeUserPreferencesSource(
            UserPreferences(
                vndRateSource = FiatRateSource.P2P,
                rubRateSource = FiatRateSource.P2P,
                vndSpreadPercent = 1.0, // +1% => 26260
                rubSpreadPercent = -2.0 // -2% => 78.4
            )
        )
        val repo = ExchangeRateRepository(dao, api, prefs)
        val result = repo.refreshAllRates()
        val saved = repo.getRatesMap()

        assertTrue("Expected no errors, got ${result.errors}", result.errors.isEmpty())
        assertEquals("BYBIT_P2P", result.vndSourceUsed)
        assertEquals("HTX_P2P", result.rubSourceUsed)
        assertEquals(0, BigDecimal("26260").compareTo(saved["VND"]!!.unitsPerUsdt))
        assertEquals(0, BigDecimal("78.4").compareTo(saved["RUB"]!!.unitsPerUsdt))
        assertEquals("BINANCE_SPOT", saved["BTC"]!!.source)
        assertEquals("BYBIT_SPOT", saved["SOL"]!!.source)
        assertEquals("COINGECKO", saved["TON"]!!.source)
    }

    @Test
    fun `loadMarket caches failed result and calls market APIs only once per refresh`() = runTest {
        val dao = InMemoryExchangeRateDao()
        val api = FakeExchangeRateApi().apply {
            bybitP2pVnd = null
            htxP2pRub = null
            coinGeckoTether = null
            openErUsd = null
            binanceSpots = mapOf("BTC" to BigDecimal("90000"))
        }
        val prefs = FakeUserPreferencesSource(
            UserPreferences(
                usdtUsdMode = UsdtUsdMode.MARKET,
                vndRateSource = FiatRateSource.P2P,
                rubRateSource = FiatRateSource.P2P
            )
        )
        val repo = ExchangeRateRepository(dao, api, prefs)
        val result = repo.refreshAllRates()

        assertEquals(1, api.coinGeckoTetherCalls)
        assertEquals(1, api.openErCalls)
        assertEquals(2, result.errors.size)
        assertEquals("CACHED", result.vndSourceUsed)
        assertEquals("CACHED", result.rubSourceUsed)
    }
}
