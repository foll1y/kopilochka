package com.kopilochka.app.data.repository

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.testfakes.FakeExchangeRateApi
import com.kopilochka.app.testfakes.FakeTransactionRunner
import com.kopilochka.app.testfakes.FakeUserPreferencesSource
import com.kopilochka.app.testfakes.InMemoryAccountDao
import com.kopilochka.app.testfakes.InMemoryCategoryDao
import com.kopilochka.app.testfakes.InMemoryCategoryRuleDao
import com.kopilochka.app.testfakes.InMemoryExchangeRateDao
import com.kopilochka.app.testfakes.InMemoryParserRuleDao
import com.kopilochka.app.testfakes.InMemoryRawNotificationDao
import com.kopilochka.app.testfakes.InMemoryTransactionDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class KopilochkaRepositoryTest {

    private fun buildRepo(): Triple<KopilochkaRepository, InMemoryAccountDao, Pair<InMemoryTransactionDao, InMemoryRawNotificationDao>> {
        val now = 1_766_174_520_000L
        val accounts = DatabaseSeeder.defaultAccounts(now).map {
            if (it.id == DefaultIds.ACC_CASH_VND || it.id == DefaultIds.ACC_VIETINBANK) {
                it.copy(currentBalance = BigDecimal("1000000"))
            } else it
        }
        val accountDao = InMemoryAccountDao(accounts)
        val catDao = InMemoryCategoryDao(DatabaseSeeder.defaultCategories(now))
        val catRuleDao = InMemoryCategoryRuleDao(DatabaseSeeder.defaultCategoryRules(now))
        val parserRuleDao = InMemoryParserRuleDao(DatabaseSeeder.defaultParserRules(now))
        val rawDao = InMemoryRawNotificationDao()
        val txDao = InMemoryTransactionDao()
        val rateDao = InMemoryExchangeRateDao(DatabaseSeeder.defaultExchangeRates(now))
        val rateRepo = ExchangeRateRepository(rateDao, FakeExchangeRateApi(), FakeUserPreferencesSource())
        val repo = KopilochkaRepository(
            accountDao = accountDao,
            categoryDao = catDao,
            categoryRuleDao = catRuleDao,
            parserRuleDao = parserRuleDao,
            rawNotificationDao = rawDao,
            transactionDao = txDao,
            transactionRunner = FakeTransactionRunner(),
            exchangeRateRepository = rateRepo
        )
        return Triple(repo, accountDao, txDao to rawDao)
    }

    @Test
    fun `adjusts tracked account balance on create, edit amount, type, account, and reverts on delete`() = runTest {
        val (repo, accountDao, _) = buildRepo()
        val ts = 1_766_174_520_000L

        // 1. Create manual EXPENSE 200k on CASH_VND (1,000,000 -> 800,000)
        val txId = repo.saveTransaction(
            existingId = null,
            type = TransactionType.EXPENSE,
            amount = BigDecimal("200000"),
            currency = "VND",
            accountId = DefaultIds.ACC_CASH_VND,
            categoryId = DefaultIds.CAT_CAFE,
            note = "Coffee",
            merchant = "Cafe",
            timestamp = ts
        )
        assertEquals(0, BigDecimal("800000").compareTo(accountDao.getById(DefaultIds.ACC_CASH_VND)!!.currentBalance))

        // 2. Edit amount to 350k (800,000 -> 650,000)
        repo.saveTransaction(
            existingId = txId,
            type = TransactionType.EXPENSE,
            amount = BigDecimal("350000"),
            currency = "VND",
            accountId = DefaultIds.ACC_CASH_VND,
            categoryId = DefaultIds.CAT_CAFE,
            note = "Coffee + cake",
            merchant = "Cafe",
            timestamp = ts
        )
        assertEquals(0, BigDecimal("650000").compareTo(accountDao.getById(DefaultIds.ACC_CASH_VND)!!.currentBalance))

        // 3. Switch type to INCOME 150k (revert -350k -> 1,000,000, apply +150k -> 1,150,000)
        repo.saveTransaction(
            existingId = txId,
            type = TransactionType.INCOME,
            amount = BigDecimal("150000"),
            currency = "VND",
            accountId = DefaultIds.ACC_CASH_VND,
            categoryId = DefaultIds.CAT_OTHER_INCOME,
            note = "Refund",
            merchant = "Cafe",
            timestamp = ts
        )
        assertEquals(0, BigDecimal("1150000").compareTo(accountDao.getById(DefaultIds.ACC_CASH_VND)!!.currentBalance))

        // 4. Move transaction to VIETINBANK (CASH_VND: 1,150,000 -> 1,000,000; VIETINBANK: 1,000,000 -> 1,150,000)
        repo.saveTransaction(
            existingId = txId,
            type = TransactionType.INCOME,
            amount = BigDecimal("150000"),
            currency = "VND",
            accountId = DefaultIds.ACC_VIETINBANK,
            categoryId = DefaultIds.CAT_OTHER_INCOME,
            note = "Refund",
            merchant = "Cafe",
            timestamp = ts
        )
        assertEquals(0, BigDecimal("1000000").compareTo(accountDao.getById(DefaultIds.ACC_CASH_VND)!!.currentBalance))
        assertEquals(0, BigDecimal("1150000").compareTo(accountDao.getById(DefaultIds.ACC_VIETINBANK)!!.currentBalance))

        // 5. Delete transaction (VIETINBANK: 1,150,000 -> 1,000,000)
        repo.deleteTransaction(txId)
        assertEquals(0, BigDecimal("1000000").compareTo(accountDao.getById(DefaultIds.ACC_VIETINBANK)!!.currentBalance))
    }

    @Test
    fun `deleting linked P2P transaction clears partner linkedTransactionId`() = runTest {
        val (repo, _, pair) = buildRepo()
        val (txDao, _) = pair
        val ts = 1_766_174_520_000L

        val txA = repo.saveTransaction(null, TransactionType.EXPENSE, BigDecimal("500000"), "VND", DefaultIds.ACC_VIETINBANK, DefaultIds.CAT_UNCATEGORIZED, "P2P", "Bybit", ts)
        val txB = repo.saveTransaction(null, TransactionType.INCOME, BigDecimal("20"), "USDT", DefaultIds.ACC_BYBIT, DefaultIds.CAT_DEPOSIT, "P2P", "VietinBank", ts)
        repo.confirmTransferLink(txA, txB)

        assertEquals(txB, txDao.getById(txA)!!.linkedTransactionId)
        assertEquals(txA, txDao.getById(txB)!!.linkedTransactionId)

        repo.deleteTransaction(txA)
        assertNull(txDao.getById(txB)!!.linkedTransactionId)
    }

    @Test
    fun `ignoring parsed notification deletes linked transaction and reverts balance`() = runTest {
        val (repo, accountDao, pair) = buildRepo()
        val (txDao, rawDao) = pair
        val ts = 1_766_174_520_000L

        val raw = RawNotificationEntity(
            id = "raw-1",
            packageName = DefaultIds.PKG_VIETINBANK,
            appLabel = "VietinBank",
            title = "iPay",
            text = "GD:-100,000 VND",
            postTime = ts,
            contentHash = "h1",
            status = RawNotificationStatus.UNPARSED.name,
            createdAt = ts,
            updatedAt = ts
        )
        rawDao.upsert(raw)

        val txId = repo.saveTransaction(
            existingId = null,
            type = TransactionType.EXPENSE,
            amount = BigDecimal("100000"),
            currency = "VND",
            accountId = DefaultIds.ACC_CASH_VND,
            categoryId = DefaultIds.CAT_OTHER_EXPENSE,
            note = "Test",
            merchant = "Test",
            timestamp = ts,
            rawNotificationId = "raw-1"
        )
        // Manually adjust balance to simulate parsed push having modified balance
        accountDao.updateBalance(DefaultIds.ACC_CASH_VND, BigDecimal("900000"), ts)

        val deleted = repo.ignoreRawNotification("raw-1", deleteLinkedTransaction = true, ignoreRule = null)
        assertTrue(deleted)
        assertNull(txDao.getById(txId))
        assertEquals(RawNotificationStatus.IGNORED.name, rawDao.getById("raw-1")!!.status)
        assertEquals(0, BigDecimal("1000000").compareTo(accountDao.getById(DefaultIds.ACC_CASH_VND)!!.currentBalance))
    }
}
