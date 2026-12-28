package com.kopilochka.app.data.backup

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.TransactionEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class BackupManagerTest {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private fun sampleTx(
        id: String,
        amount: String,
        updatedAt: Long,
        deletedAt: Long? = null,
        note: String? = "test"
    ) = TransactionEntity(
        id = id,
        type = "EXPENSE",
        originalAmount = BigDecimal(amount),
        originalCurrency = "VND",
        rateToUsdt = BigDecimal("0.000038461538"),
        usdtToUsd = BigDecimal.ONE,
        usdtToRub = BigDecimal("83.5"),
        usdtToVnd = BigDecimal("26000"),
        accountId = DefaultIds.ACC_VIETINBANK,
        categoryId = DefaultIds.CAT_MOMO,
        merchant = "MoMo, \"TopUp\"",
        note = note,
        timestamp = 1_766_174_520_000L,
        source = "NOTIFICATION",
        createdAt = 1_766_174_520_000L,
        updatedAt = updatedAt,
        deletedAt = deletedAt
    )

    @Test
    fun `JSON serialization round-trip preserves exact BigDecimal values`() {
        val original = BackupPayload(
            schemaVersion = 1,
            exportedAt = 1_766_174_520_000L,
            appVersion = "1.0.0",
            accounts = DatabaseSeeder.defaultAccounts(1_000L),
            transactions = listOf(sampleTx("uuid-1", "148000.123456", updatedAt = 5_000L))
        )

        val encoded = json.encodeToString(BackupPayload.serializer(), original)
        val decoded = json.decodeFromString(BackupPayload.serializer(), encoded)

        assertEquals(1, decoded.schemaVersion)
        assertEquals(0, BigDecimal("148000.123456").compareTo(decoded.transactions.first().originalAmount))
        assertEquals(0, BigDecimal("0.000038461538").compareTo(decoded.transactions.first().rateToUsdt))
    }

    @Test
    fun `LWW merge prefers newer updatedAt and preserves newer tombstones`() {
        val local = listOf(
            sampleTx("id-1", "100", updatedAt = 100L),
            sampleTx("id-2", "200", updatedAt = 500L),
            sampleTx("id-3", "300", updatedAt = 100L)
        )
        val incoming = listOf(
            sampleTx("id-1", "150", updatedAt = 200L), // newer wins
            sampleTx("id-2", "250", updatedAt = 300L), // older ignored
            sampleTx("id-3", "300", updatedAt = 250L, deletedAt = 250L), // newer tombstone wins
            sampleTx("id-4", "400", updatedAt = 50L) // brand new added
        )

        val merged = BackupMerger.mergeByUpdatedAt(local, incoming, { it.id }, { it.updatedAt })
            .associateBy { it.id }

        assertEquals(4, merged.size)
        assertEquals(0, BigDecimal("150").compareTo(merged["id-1"]!!.originalAmount))
        assertEquals(0, BigDecimal("200").compareTo(merged["id-2"]!!.originalAmount))
        assertNotNull(merged["id-3"]!!.deletedAt)
        assertEquals(0, BigDecimal("400").compareTo(merged["id-4"]!!.originalAmount))
    }

    @Test
    fun `CsvExporter includes UTF-8 BOM and escapes RFC-4180 quotes and commas`() {
        val accounts = DatabaseSeeder.defaultAccounts(1_000L).associateBy { it.id }
        val categories = DatabaseSeeder.defaultCategories(1_000L).associateBy { it.id }
        val csv = CsvExporter.buildCsv(
            transactions = listOf(sampleTx("uuid-1", "148000", updatedAt = 1_000L, note = "line1, line2")),
            accounts = accounts,
            categories = categories
        )

        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"MoMo, \"\"TopUp\"\"\""))
        assertTrue(csv.contains("\"line1, line2\""))
        assertTrue(csv.contains("148000"))
    }

    @Test
    fun `BackupPayload v2 preserves UserPreferences round-trip`() {
        val prefs = com.kopilochka.app.data.preferences.UserPreferences(
            displayCurrency = com.kopilochka.app.domain.model.DisplayCurrency.USD,
            vndSpreadPercent = 1.25,
            manualUsdtToVnd = BigDecimal("26450"),
            accentPreset = com.kopilochka.app.domain.model.AccentPreset.SKY,
            extraTrackedPackages = setOf("com.custom.bank")
        )
        val payload = BackupPayload(
            schemaVersion = 2,
            appVersion = "1.2.0",
            preferences = prefs
        )
        val encoded = json.encodeToString(BackupPayload.serializer(), payload)
        val decoded = json.decodeFromString(BackupPayload.serializer(), encoded)
        assertEquals(2, decoded.schemaVersion)
        assertNotNull(decoded.preferences)
        assertEquals(com.kopilochka.app.domain.model.DisplayCurrency.USD, decoded.preferences!!.displayCurrency)
        assertEquals(0, BigDecimal("26450").compareTo(decoded.preferences!!.manualUsdtToVnd))
        assertEquals(setOf("com.custom.bank"), decoded.preferences!!.extraTrackedPackages)
    }

    @Test
    fun `CsvExporter neutralizes Excel formula injection in text fields`() {
        val accounts = DatabaseSeeder.defaultAccounts(1_000L).associateBy { it.id }
        val categories = DatabaseSeeder.defaultCategories(1_000L).associateBy { it.id }
        val tx = sampleTx("uuid-inj", "100", updatedAt = 1_000L, note = "=CMD|'/C calc'!A0").copy(
            merchant = "+SUM(A1:A2)"
        )
        val csv = CsvExporter.buildCsv(listOf(tx), accounts, categories)
        assertTrue(csv.contains("'=CMD|'/C calc'!A0"))
        assertTrue(csv.contains("'+SUM(A1:A2)"))
    }

    @Test
    fun `BackupPayload v3 preserves counterparties, transactionRules, counterpartyAccount, and feedTypeFilter`() {
        val cp = com.kopilochka.app.data.local.entity.CounterpartyEntity(
            id = "cp-1",
            displayName = "Аренда",
            accountNumber = "0562137304",
            defaultCategoryId = DefaultIds.CAT_HOUSING,
            createdAt = 100L,
            updatedAt = 200L
        )
        val rule = com.kopilochka.app.data.local.entity.TransactionRuleEntity(
            id = "tr-1",
            name = "MoMo",
            textContains = "MoMo",
            minAmount = BigDecimal("10000"),
            setCategoryId = DefaultIds.CAT_MOMO,
            createdAt = 100L,
            updatedAt = 200L
        )
        val prefs = com.kopilochka.app.data.preferences.UserPreferences(
            feedTypeFilter = com.kopilochka.app.domain.model.TransactionType.EXPENSE
        )
        val payload = BackupPayload(
            schemaVersion = 3,
            appVersion = "1.3.0",
            transactions = listOf(sampleTx("uuid-3", "150000", 200L).copy(counterpartyAccount = "0562137304")),
            counterparties = listOf(cp),
            transactionRules = listOf(rule),
            preferences = prefs
        )
        val encoded = json.encodeToString(BackupPayload.serializer(), payload)
        val decoded = json.decodeFromString(BackupPayload.serializer(), encoded)
        assertEquals(3, decoded.schemaVersion)
        assertEquals("0562137304", decoded.transactions.first().counterpartyAccount)
        assertEquals(1, decoded.counterparties.size)
        assertEquals("Аренда", decoded.counterparties.first().displayName)
        assertEquals(1, decoded.transactionRules.size)
        assertEquals(0, BigDecimal("10000").compareTo(decoded.transactionRules.first().minAmount!!))
        assertEquals(com.kopilochka.app.domain.model.TransactionType.EXPENSE, decoded.preferences?.feedTypeFilter)
    }

    @Test
    fun `BackupPayload v2 JSON decodes cleanly with default empty v3 lists`() {
        val legacyJson = """{"schemaVersion":2,"exportedAt":1000,"appVersion":"1.2.0","transactions":[],"preferences":{"displayCurrency":"VND"}}"""
        val decoded = json.decodeFromString(BackupPayload.serializer(), legacyJson)
        assertEquals(2, decoded.schemaVersion)
        assertTrue(decoded.counterparties.isEmpty())
        assertTrue(decoded.transactionRules.isEmpty())
        assertEquals(null, decoded.preferences?.feedTypeFilter)
    }

    @Test
    fun `reconcileMergedAccountBalances updates CASH balance for newly merged transactions without rolling back BANK balance`() {
        val localCash = DatabaseSeeder.defaultAccounts(1_000L).first { it.id == DefaultIds.ACC_CASH_VND }
            .copy(currentBalance = BigDecimal("1000000"), updatedAt = 500L)
        val incomingCash = localCash.copy(currentBalance = BigDecimal("800000"), updatedAt = 400L)
        val localBank = DatabaseSeeder.defaultAccounts(1_000L).first { it.id == DefaultIds.ACC_VIETINBANK }
            .copy(currentBalance = BigDecimal("500000"), updatedAt = 1_766_200_000_000L)

        val incomingExpenseCash = sampleTx("tx-cash-new", "200000", updatedAt = 600L).copy(
            accountId = DefaultIds.ACC_CASH_VND
        )
        val olderIncomingBankTx = sampleTx("tx-bank-old", "100000", updatedAt = 600L).copy(
            accountId = DefaultIds.ACC_VIETINBANK,
            timestamp = 1_766_100_000_000L
        )

        val mergedAccountsRaw = BackupMerger.mergeByUpdatedAt(
            listOf(localCash, localBank),
            listOf(incomingCash),
            { it.id },
            { it.updatedAt }
        )
        val mergedTxs = BackupMerger.mergeByUpdatedAt(
            emptyList(),
            listOf(incomingExpenseCash, olderIncomingBankTx),
            { it.id },
            { it.updatedAt }
        )
        val reconciled = BackupMerger.reconcileMergedAccountBalances(
            localAccounts = listOf(localCash, localBank),
            incomingAccounts = listOf(incomingCash),
            mergedAccounts = mergedAccountsRaw,
            localTransactions = emptyList(),
            incomingTransactions = listOf(incomingExpenseCash, olderIncomingBankTx),
            mergedTransactions = mergedTxs
        ).associateBy { it.id }

        // Local CASH (1,000,000) won LWW, minus newly merged 200,000 expense => 800,000
        assertEquals(0, BigDecimal("800000").compareTo(reconciled[DefaultIds.ACC_CASH_VND]!!.currentBalance))
        // BANK balance (500,000) is newer than olderIncomingBankTx => stays 500,000
        assertEquals(0, BigDecimal("500000").compareTo(reconciled[DefaultIds.ACC_VIETINBANK]!!.currentBalance))
    }
}
