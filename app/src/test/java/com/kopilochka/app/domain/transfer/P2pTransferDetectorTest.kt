package com.kopilochka.app.domain.transfer

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class P2pTransferDetectorTest {

    private val detector = P2pTransferDetector()
    private val accounts = DatabaseSeeder.defaultAccounts(1_000L).associateBy { it.id }

    private fun tx(
        id: String,
        accountId: String,
        type: String,
        amount: String,
        currency: String,
        timestamp: Long
    ) = TransactionEntity(
        id = id,
        type = type,
        originalAmount = BigDecimal(amount),
        originalCurrency = currency,
        rateToUsdt = BigDecimal.ONE,
        usdtToUsd = BigDecimal.ONE,
        usdtToRub = BigDecimal("83.5"),
        usdtToVnd = BigDecimal("26000"),
        accountId = accountId,
        categoryId = DefaultIds.CAT_UNCATEGORIZED,
        timestamp = timestamp,
        source = "NOTIFICATION",
        createdAt = timestamp,
        updatedAt = timestamp
    )

    @Test
    fun `matches Bybit withdrawal with VietinBank deposit within window and tolerance`() {
        val bybitOut = tx("tx_bybit", DefaultIds.ACC_BYBIT, "EXPENSE", "100", "USDT", 1_000_000L)
        val bankIn = tx("tx_bank", DefaultIds.ACC_VIETINBANK, "INCOME", "2560000", "VND", 1_000_000L + 5 * 60_000L)

        val match = detector.findBestMatch(
            newTransaction = bankIn,
            newAccount = accounts[DefaultIds.ACC_VIETINBANK]!!,
            candidates = listOf(bybitOut),
            accountsById = accounts
        )
        assertNotNull(match)
        assertEquals("tx_bybit", match?.id)
    }

    @Test
    fun `rejects pair outside 20 minute window`() {
        val bybitOut = tx("tx_bybit", DefaultIds.ACC_BYBIT, "EXPENSE", "100", "USDT", 1_000_000L)
        val bankIn = tx("tx_bank", DefaultIds.ACC_VIETINBANK, "INCOME", "2600000", "VND", 1_000_000L + 25 * 60_000L)

        val match = detector.findBestMatch(
            newTransaction = bankIn,
            newAccount = accounts[DefaultIds.ACC_VIETINBANK]!!,
            candidates = listOf(bybitOut),
            accountsById = accounts
        )
        assertNull(match)
    }

    @Test
    fun `rejects pair outside 5 percent amount tolerance`() {
        val bybitOut = tx("tx_bybit", DefaultIds.ACC_BYBIT, "EXPENSE", "100", "USDT", 1_000_000L)
        val bankIn = tx("tx_bank", DefaultIds.ACC_VIETINBANK, "INCOME", "2200000", "VND", 1_000_000L + 2 * 60_000L)

        val match = detector.findBestMatch(
            newTransaction = bankIn,
            newAccount = accounts[DefaultIds.ACC_VIETINBANK]!!,
            candidates = listOf(bybitOut),
            accountsById = accounts
        )
        assertNull(match)
    }

    @Test
    fun `rejects ambiguous match when two candidates have identical amount within 2 minutes`() {
        val bybitOut1 = tx("tx_bybit_1", DefaultIds.ACC_BYBIT, "EXPENSE", "100", "USDT", 1_000_000L)
        val bybitOut2 = tx("tx_bybit_2", DefaultIds.ACC_BYBIT, "EXPENSE", "100", "USDT", 1_000_000L + 60_000L)
        val bankIn = tx("tx_bank", DefaultIds.ACC_VIETINBANK, "INCOME", "2600000", "VND", 1_000_000L + 3 * 60_000L)

        val match = detector.findBestMatch(
            newTransaction = bankIn,
            newAccount = accounts[DefaultIds.ACC_VIETINBANK]!!,
            candidates = listOf(bybitOut1, bybitOut2),
            accountsById = accounts
        )
        assertNull(match)
    }

    @Test
    fun `skips candidate that already has a suggested link`() {
        val alreadySuggested = tx("tx_bybit_used", DefaultIds.ACC_BYBIT, "EXPENSE", "100", "USDT", 1_000_000L)
            .copy(suggestedLinkTransactionId = "tx_other")
        val bankIn = tx("tx_bank", DefaultIds.ACC_VIETINBANK, "INCOME", "2600000", "VND", 1_000_000L + 2 * 60_000L)

        val match = detector.findBestMatch(
            newTransaction = bankIn,
            newAccount = accounts[DefaultIds.ACC_VIETINBANK]!!,
            candidates = listOf(alreadySuggested),
            accountsById = accounts
        )
        assertNull(match)
    }
}

