package com.kopilochka.app.domain.currency

import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.model.RateCalculationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode

class CurrencyConverterTest {

    private val snapshot = RateSnapshot(
        rateToUsdt = BigDecimal.ONE,
        usdtToUsd = BigDecimal.ONE,
        usdtToRub = BigDecimal("83.5"),
        usdtToVnd = BigDecimal("26000")
    )

    @Test
    fun `preserves exact original amount for same currency`() {
        val res = CurrencyConverter.convert(BigDecimal("755000"), "VND", snapshot)
        assertEquals(0, BigDecimal("755000").compareTo(res.vnd))
        assertTrue(res.usd.setScale(2, RoundingMode.HALF_UP) == BigDecimal("29.04"))
        assertTrue(res.rub.setScale(2, RoundingMode.HALF_UP) == BigDecimal("2424.71"))
    }

    @Test
    fun `converts BTC through USDT hub`() {
        val btcSnapshot = RateSnapshot(
            rateToUsdt = BigDecimal("50000"),
            usdtToUsd = BigDecimal.ONE,
            usdtToRub = BigDecimal("80"),
            usdtToVnd = BigDecimal("26000")
        )
        val res = CurrencyConverter.convert(BigDecimal("0.01"), "BTC", btcSnapshot)
        assertEquals(0, BigDecimal("500").compareTo(res.usdt))
        assertEquals(0, BigDecimal("500").compareTo(res.usd))
        assertEquals(0, BigDecimal("40000").compareTo(res.rub))
        assertEquals(0, BigDecimal("13000000").compareTo(res.vnd))
    }

    @Test
    fun `distinguishes historical vs current rate mode`() {
        val tx = TransactionEntity(
            id = "tx1",
            type = "EXPENSE",
            originalAmount = BigDecimal("100"),
            originalCurrency = "USDT",
            rateToUsdt = BigDecimal.ONE,
            usdtToUsd = BigDecimal.ONE,
            usdtToRub = BigDecimal("80"),
            usdtToVnd = BigDecimal("25000"),
            accountId = "acc_binance",
            categoryId = "cat_uncategorized",
            timestamp = 1_000L,
            source = "NOTIFICATION",
            createdAt = 1_000L,
            updatedAt = 1_000L
        )
        val currentRates = mapOf(
            "USD" to ExchangeRateEntity("USD", BigDecimal.ONE, BigDecimal.ONE, "FIX", 2_000L),
            "RUB" to ExchangeRateEntity("RUB", BigDecimal("0.01"), BigDecimal("100"), "P2P", 2_000L),
            "VND" to ExchangeRateEntity("VND", BigDecimal("0.000038"), BigDecimal("26500"), "P2P", 2_000L)
        )

        val historical = CurrencyConverter.convertTransaction(tx, RateCalculationMode.AT_TRANSACTION_TIME, currentRates)
        val current = CurrencyConverter.convertTransaction(tx, RateCalculationMode.CURRENT, currentRates)

        assertEquals(0, BigDecimal("8000").compareTo(historical.rub))
        assertEquals(0, BigDecimal("2500000").compareTo(historical.vnd))
        assertEquals(0, BigDecimal("10000").compareTo(current.rub))
        assertEquals(0, BigDecimal("2650000").compareTo(current.vnd))
    }

    @Test
    fun `formats negative USD with minus before dollar sign`() {
        assertEquals("-$50", CurrencyConverter.formatAmount(BigDecimal("-50"), "USD"))
        assertEquals("-$1 234.56", CurrencyConverter.formatAmount(BigDecimal("-1234.56"), "USD"))
        assertEquals("$50", CurrencyConverter.formatAmount(BigDecimal("50"), "USD"))
    }

    @Test
    fun `unknown offline crypto defaults to zero rate and reports hasMissingRate`() {
        val snap = CurrencyConverter.snapshotFromMap("PEPE", emptyMap())
        assertEquals(0, BigDecimal.ZERO.compareTo(snap.rateToUsdt))

        val tx = TransactionEntity(
            id = "tx-pepe",
            type = "INCOME",
            originalAmount = BigDecimal("100000"),
            originalCurrency = "PEPE",
            rateToUsdt = snap.rateToUsdt,
            usdtToUsd = snap.usdtToUsd,
            usdtToRub = snap.usdtToRub,
            usdtToVnd = snap.usdtToVnd,
            accountId = "acc_binance",
            categoryId = "cat_deposit",
            timestamp = 1_000L,
            source = "NOTIFICATION",
            createdAt = 1_000L,
            updatedAt = 1_000L
        )
        val converted = CurrencyConverter.convertTransaction(tx, RateCalculationMode.AT_TRANSACTION_TIME, emptyMap())
        assertEquals(0, BigDecimal.ZERO.compareTo(converted.usd))
        assertTrue(CurrencyConverter.hasMissingRate(tx, RateCalculationMode.AT_TRANSACTION_TIME, emptyMap()))
        assertTrue(CurrencyConverter.hasMissingRate(tx, RateCalculationMode.CURRENT, emptyMap()))
    }
}
