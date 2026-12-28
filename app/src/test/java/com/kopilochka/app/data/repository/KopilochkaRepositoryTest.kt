package com.kopilochka.app.data.repository

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.rules.RetroactiveMatch
import com.kopilochka.app.testfakes.FakeExchangeRateApi
import com.kopilochka.app.testfakes.FakeTransactionRunner
import com.kopilochka.app.testfakes.FakeUserPreferencesSource
import com.kopilochka.app.testfakes.InMemoryAccountDao
import com.kopilochka.app.testfakes.InMemoryCategoryDao
import com.kopilochka.app.testfakes.InMemoryCategoryRuleDao
import com.kopilochka.app.testfakes.InMemoryCounterpartyDao
import com.kopilochka.app.testfakes.InMemoryExchangeRateDao
import com.kopilochka.app.testfakes.InMemoryParserRuleDao
import com.kopilochka.app.testfakes.InMemoryRawNotificationDao
import com.kopilochka.app.testfakes.InMemoryTransactionDao
import com.kopilochka.app.testfakes.InMemoryTransactionRuleDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class KopilochkaRepositoryTest {

    private data class RepoFixture(
        val repo: KopilochkaRepository,
        val accountDao: InMemoryAccountDao,
        val txDao: InMemoryTransactionDao,
        val rawDao: InMemoryRawNotificationDao,
        val cpDao: InMemoryCounterpartyDao,
        val txRuleDao: InMemoryTransactionRuleDao
    )

    private fun buildFixture(): RepoFixture {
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
        val cpDao = InMemoryCounterpartyDao()
        val txRuleDao = InMemoryTransactionRuleDao()
        val rateDao = InMemoryExchangeRateDao(DatabaseSeeder.defaultExchangeRates(now))
        val rateRepo = ExchangeRateRepository(rateDao, FakeExchangeRateApi(), FakeUserPreferencesSource())
        val repo = KopilochkaRepository(
            accountDao = accountDao,
            categoryDao = catDao,
            categoryRuleDao = catRuleDao,
            parserRuleDao = parserRuleDao,
            rawNotificationDao = rawDao,
            transactionDao = txDao,
            counterpartyDao = cpDao,
            transactionRuleDao = txRuleDao,
            transactionRunner = FakeTransactionRunner(),
            exchangeRateRepository = rateRepo
        )
        return RepoFixture(repo, accountDao, txDao, rawDao, cpDao, txRuleDao)
    }

    private fun buildRepo(): Triple<KopilochkaRepository, InMemoryAccountDao, Pair<InMemoryTransactionDao, InMemoryRawNotificationDao>> {
        val f = buildFixture()
        return Triple(f.repo, f.accountDao, f.txDao to f.rawDao)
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

    @Test
    fun `applyRetroactiveMatches updates fields without breaking balance and deletes with revert`() = runTest {
        val f = buildFixture()
        val ts = 1_766_174_520_000L

        val tx1 = f.repo.saveTransaction(null, TransactionType.EXPENSE, BigDecimal("100000"), "VND", DefaultIds.ACC_CASH_VND, DefaultIds.CAT_UNCATEGORIZED, "MoMo 1", "VietinBank", ts)
        val tx2 = f.repo.saveTransaction(null, TransactionType.EXPENSE, BigDecimal("200000"), "VND", DefaultIds.ACC_CASH_VND, DefaultIds.CAT_UNCATEGORIZED, "MoMo 2", "VietinBank", ts)
        // Balance: 1,000,000 - 100,000 - 200,000 = 700,000
        assertEquals(0, BigDecimal("700000").compareTo(f.accountDao.getById(DefaultIds.ACC_CASH_VND)!!.currentBalance))

        val affected = f.repo.applyRetroactiveMatches(
            listOf(
                RetroactiveMatch(f.txDao.getById(tx1)!!, newMerchant = "MoMo", newCategoryId = DefaultIds.CAT_MOMO, newType = null, willDelete = false),
                RetroactiveMatch(f.txDao.getById(tx2)!!, newMerchant = null, newCategoryId = null, newType = null, willDelete = true)
            )
        )
        assertEquals(2, affected)
        assertEquals("MoMo", f.txDao.getById(tx1)!!.merchant)
        assertEquals(DefaultIds.CAT_MOMO, f.txDao.getById(tx1)!!.categoryId)
        assertNull(f.txDao.getById(tx2))
        // Deleting tx2 (200k EXPENSE) reverts balance to 900,000
        assertEquals(0, BigDecimal("900000").compareTo(f.accountDao.getById(DefaultIds.ACC_CASH_VND)!!.currentBalance))
    }

    @Test
    fun `upsertCounterparty deduplicates by accountNumber`() = runTest {
        val f = buildFixture()
        val first = f.repo.upsertCounterparty(
            CounterpartyEntity("cp-1", "Старое имя", "0562 137 304", null, DefaultIds.CAT_MOMO, null, null, 1L, 1L)
        )
        val second = f.repo.upsertCounterparty(
            CounterpartyEntity("cp-2", "Новое имя", "0562137304", null, DefaultIds.CAT_HOUSING, null, null, 2L, 2L)
        )
        assertEquals(first.id, second.id)
        val active = f.cpDao.getActive()
        assertEquals(1, active.size)
        assertEquals("Новое имя", active.first().displayName)
        assertEquals("0562137304", active.first().accountNumber)
    }

    @Test
    fun `deleteCategoryAndReassign clears category references in counterparties and transaction rules`() = runTest {
        val f = buildFixture()
        f.cpDao.upsert(
            CounterpartyEntity("cp-1", "Тест", "123456", null, DefaultIds.CAT_CAFE, null, null, 1L, 1L)
        )
        f.txRuleDao.upsert(
            TransactionRuleEntity("tr-1", "Rule", textContains = "cafe", setCategoryId = DefaultIds.CAT_CAFE, createdAt = 1L, updatedAt = 1L)
        )
        f.repo.deleteCategoryAndReassign(DefaultIds.CAT_CAFE, DefaultIds.CAT_UNCATEGORIZED)
        assertNull(f.cpDao.getActive().first().defaultCategoryId)
        assertNull(f.txRuleDao.getActiveEnabled().first().setCategoryId)
    }

    @Test
    fun `editing or deleting older BANK transaction does not shift newer bank balance`() = runTest {
        val f = buildFixture()
        val olderTs = 1_766_174_520_000L
        val newerTs = olderTs + 3_600_000L

        val oldTxId = f.repo.saveTransaction(null, TransactionType.EXPENSE, BigDecimal("100000"), "VND", DefaultIds.ACC_VIETINBANK, DefaultIds.CAT_CAFE, "Old", "Cafe", olderTs)
        f.repo.saveTransaction(null, TransactionType.EXPENSE, BigDecimal("50000"), "VND", DefaultIds.ACC_VIETINBANK, DefaultIds.CAT_CAFE, "New", "Cafe", newerTs)
        // Simulate bank SDC balance synced to 850,000
        f.accountDao.updateBalance(DefaultIds.ACC_VIETINBANK, BigDecimal("850000"), newerTs)

        // Edit older transaction amount: bank balance must stay 850,000
        f.repo.saveTransaction(oldTxId, TransactionType.EXPENSE, BigDecimal("250000"), "VND", DefaultIds.ACC_VIETINBANK, DefaultIds.CAT_CAFE, "Old edited", "Cafe", olderTs)
        assertEquals(0, BigDecimal("850000").compareTo(f.accountDao.getById(DefaultIds.ACC_VIETINBANK)!!.currentBalance))

        // Delete older transaction: bank balance must still stay 850,000
        f.repo.deleteTransaction(oldTxId)
        assertEquals(0, BigDecimal("850000").compareTo(f.accountDao.getById(DefaultIds.ACC_VIETINBANK)!!.currentBalance))
    }
}
