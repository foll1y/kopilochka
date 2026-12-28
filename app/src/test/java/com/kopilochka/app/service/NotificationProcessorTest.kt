package com.kopilochka.app.service

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.data.repository.ExchangeRateRepository
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.testfakes.FakeExchangeRateApi
import com.kopilochka.app.testfakes.FakeSeedEnsure
import com.kopilochka.app.testfakes.FakeTransactionRunner
import com.kopilochka.app.testfakes.FakeUserPreferencesSource
import com.kopilochka.app.testfakes.InMemoryAccountDao
import com.kopilochka.app.testfakes.InMemoryCategoryRuleDao
import com.kopilochka.app.testfakes.InMemoryCounterpartyDao
import com.kopilochka.app.testfakes.InMemoryExchangeRateDao
import com.kopilochka.app.testfakes.InMemoryParserRuleDao
import com.kopilochka.app.testfakes.InMemoryRawNotificationDao
import com.kopilochka.app.testfakes.InMemoryTransactionDao
import com.kopilochka.app.testfakes.InMemoryTransactionRuleDao
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class NotificationProcessorTest {

    private fun buildFixture(seedAccounts: Boolean = true): Fixture {
        val now = 1_766_174_520_000L
        val accountDao = InMemoryAccountDao(
            if (seedAccounts) DatabaseSeeder.defaultAccounts(now) else emptyList()
        )
        val categoryRuleDao = InMemoryCategoryRuleDao(DatabaseSeeder.defaultCategoryRules(now))
        val parserRuleDao = InMemoryParserRuleDao(DatabaseSeeder.defaultParserRules(now))
        val rawDao = InMemoryRawNotificationDao()
        val txDao = InMemoryTransactionDao()
        val cpDao = InMemoryCounterpartyDao()
        val txRuleDao = InMemoryTransactionRuleDao()
        val rateDao = InMemoryExchangeRateDao(DatabaseSeeder.defaultExchangeRates(now))
        val rateRepo = ExchangeRateRepository(rateDao, FakeExchangeRateApi(), FakeUserPreferencesSource())
        val seedEnsure = FakeSeedEnsure()
        val processor = NotificationProcessor(
            seedEnsure = seedEnsure,
            transactionRunner = FakeTransactionRunner(),
            accountDao = accountDao,
            categoryRuleDao = categoryRuleDao,
            parserRuleDao = parserRuleDao,
            rawNotificationDao = rawDao,
            transactionDao = txDao,
            counterpartyDao = cpDao,
            transactionRuleDao = txRuleDao,
            exchangeRateRepository = rateRepo
        )
        return Fixture(processor, accountDao, rawDao, txDao, cpDao, txRuleDao, seedEnsure)
    }

    private data class Fixture(
        val processor: NotificationProcessor,
        val accountDao: InMemoryAccountDao,
        val rawDao: InMemoryRawNotificationDao,
        val txDao: InMemoryTransactionDao,
        val cpDao: InMemoryCounterpartyDao,
        val txRuleDao: InMemoryTransactionRuleDao,
        val seedEnsure: FakeSeedEnsure
    )

    @Test
    fun `concurrent identical pushes produce only one transaction and single balance update`() = runTest {
        val f = buildFixture()
        val title = "VietQR Payment"
        val text = "You made a payment of 50 USDT via VietQR."
        val postTime = 1_766_174_520_000L

        val outcomes = listOf(
            async { f.processor.process(DefaultIds.PKG_BINANCE, "Binance", title, text, postTime, allowNetworkRateLookup = false) },
            async { f.processor.process(DefaultIds.PKG_BINANCE, "Binance", title, text, postTime, allowNetworkRateLookup = false) }
        ).awaitAll()

        val activeTxs = f.txDao.getAllIncludingDeleted().filter { it.deletedAt == null }
        assertEquals(1, activeTxs.size)
        assertEquals(1, outcomes.count { it.status == RawNotificationStatus.PARSED })
        assertEquals(1, outcomes.count { it.status == RawNotificationStatus.DUPLICATE })
    }

    @Test
    fun `InboxStyle re-emitted line after 5 minutes is deduplicated within 24h window`() = runTest {
        val f = buildFixture()
        val t0 = 1_766_174_520_000L
        val first = f.processor.process(
            packageName = DefaultIds.PKG_BINANCE,
            appLabel = "Binance",
            title = "Payments",
            text = "You made a payment of 100000 VND via VietQR.",
            postTime = t0,
            allowNetworkRateLookup = false,
            dedupWindowMs = NotificationProcessor.INBOX_STYLE_DEDUP_WINDOW_MS
        )
        val second = f.processor.process(
            packageName = DefaultIds.PKG_BINANCE,
            appLabel = "Binance",
            title = "Payments",
            text = "You made a payment of 100000 VND via VietQR.",
            postTime = t0 + 5 * 60_000L, // 5 min later (> 3m semantic window, < 24h InboxStyle window)
            allowNetworkRateLookup = false,
            dedupWindowMs = NotificationProcessor.INBOX_STYLE_DEDUP_WINDOW_MS
        )

        assertEquals(RawNotificationStatus.PARSED, first.status)
        assertEquals(RawNotificationStatus.DUPLICATE, second.status)
        assertEquals(1, f.txDao.getAllIncludingDeleted().size)
        assertEquals(1, f.rawDao.getAllIncludingDeleted().size) // no spam duplicate row inserted
    }

    @Test
    fun `reparseUnparsedNotifications does not roll back newer account balance`() = runTest {
        val f = buildFixture()
        val now = 1_766_200_000_000L
        // Newer push already synced VietinBank balance to 500,000 VND
        val acc = f.accountDao.getById(DefaultIds.ACC_VIETINBANK)!!
        f.accountDao.upsert(acc.copy(currentBalance = BigDecimal("500000"), updatedAt = now))

        // Insert older UNPARSED VietinBank push with SDC: 18,238 VND
        f.rawDao.upsert(
            RawNotificationEntity(
                id = "raw-old",
                packageName = DefaultIds.PKG_VIETINBANK,
                appLabel = "VietinBank",
                title = "iPay",
                text = "VietinBank:10/12/2025 03:02\nTK:107888445016\nGD:-148,000 VND\nSDC:18,238 VND\nND:MoMo CASHIN",
                postTime = now - 7 * 24 * 60 * 60_000L,
                contentHash = "hash-old",
                status = RawNotificationStatus.UNPARSED.name,
                createdAt = now - 7 * 24 * 60 * 60_000L,
                updatedAt = now - 7 * 24 * 60 * 60_000L
            )
        )

        val summary = f.processor.reparseUnparsedNotifications(allowNetworkRateLookup = false)
        assertEquals(1, summary.newlyParsed)
        val after = f.accountDao.getById(DefaultIds.ACC_VIETINBANK)!!
        assertEquals(0, BigDecimal("500000").compareTo(after.currentBalance))
    }

    @Test
    fun `security OTP push is saved masked in raw_notifications`() = runTest {
        val f = buildFixture()
        val outcome = f.processor.process(
            packageName = DefaultIds.PKG_BYBIT,
            appLabel = "Bybit",
            title = "Verification code",
            text = "Your verification code is 482910. Do not share it.",
            postTime = 1_766_174_520_000L,
            allowNetworkRateLookup = false
        )
        assertEquals(RawNotificationStatus.IGNORED, outcome.status)
        val saved = f.rawDao.getById(outcome.rawNotificationId)!!
        assertFalse("OTP must not be stored in plaintext", saved.text.contains("482910"))
        assertEquals(NotificationProcessor.MASKED_SECURITY_TEXT, saved.text)
    }

    @Test
    fun `handles empty accounts table safely without crashing`() = runTest {
        val f = buildFixture(seedAccounts = false)
        val outcome = f.processor.process(
            packageName = DefaultIds.PKG_BINANCE,
            appLabel = "Binance",
            title = "VietQR",
            text = "You made a payment of 100000 VND via VietQR.",
            postTime = 1_766_174_520_000L,
            allowNetworkRateLookup = false
        )
        assertEquals(RawNotificationStatus.UNPARSED, outcome.status)
        assertTrue(f.seedEnsure.forceCalls >= 1)
    }

    @Test
    fun `VietinBank MoMo push cleans merchant, extracts counterpartyAccount, and preserves raw note`() = runTest {
        val f = buildFixture()
        val outcome = f.processor.process(
            packageName = DefaultIds.PKG_VIETINBANK,
            appLabel = "VietinBank",
            title = "Уведомление пользовательского приложения",
            text = "VietinBank:20/12/2025 03:02\nTK:107888445016\nGD:-148,000 VND\nSDC:18,238 VND\nND:MoMo CASHIN 0562137304 162915113790 2009",
            postTime = 1_766_174_520_000L,
            allowNetworkRateLookup = false
        )
        assertEquals(RawNotificationStatus.PARSED, outcome.status)
        val tx = f.txDao.getById(outcome.transactionId!!)!!
        assertEquals("MoMo", tx.merchant)
        assertEquals("0562137304", tx.counterpartyAccount)
        assertEquals("MoMo CASHIN 0562137304 162915113790 2009", tx.note)
    }

    @Test
    fun `saved counterparty overrides merchant and category for matching account number`() = runTest {
        val f = buildFixture()
        f.cpDao.upsert(
            CounterpartyEntity(
                id = "cp-landlord",
                displayName = "Хозяин квартиры",
                accountNumber = "121957409788",
                defaultCategoryId = DefaultIds.CAT_HOUSING,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        val outcome = f.processor.process(
            packageName = DefaultIds.PKG_VIETINBANK,
            appLabel = "VietinBank",
            title = "",
            text = "VietinBank:20/12/2025 02:56\nTK:107888445016\nGD:-140,000 VND\nSDC:166,238 VND\nND:140D61220R6Q9K5H 121957409788",
            postTime = 1_766_174_520_000L,
            allowNetworkRateLookup = false
        )
        assertEquals(RawNotificationStatus.PARSED, outcome.status)
        val tx = f.txDao.getById(outcome.transactionId!!)!!
        assertEquals("Хозяин квартиры", tx.merchant)
        assertEquals(DefaultIds.CAT_HOUSING, tx.categoryId)
        assertEquals("121957409788", tx.counterpartyAccount)
    }

    @Test
    fun `ignore TransactionRuleEntity skips transaction creation and leaves balance untouched`() = runTest {
        val f = buildFixture()
        val beforeBal = f.accountDao.getById(DefaultIds.ACC_VIETINBANK)!!.currentBalance
        f.txRuleDao.upsert(
            TransactionRuleEntity(
                id = "tr-ignore",
                name = "Ignore own MoMo",
                textContains = "CASHIN",
                actionIgnore = true,
                priority = 10,
                isEnabled = true,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        val outcome = f.processor.process(
            packageName = DefaultIds.PKG_VIETINBANK,
            appLabel = "VietinBank",
            title = "iPay",
            text = "VietinBank:20/12/2025 03:02\nTK:107888445016\nGD:-148,000 VND\nSDC:18,238 VND\nND:MoMo CASHIN 0562137304",
            postTime = 1_766_174_520_000L,
            allowNetworkRateLookup = false
        )
        assertEquals(RawNotificationStatus.IGNORED, outcome.status)
        assertTrue(f.txDao.getActive().isEmpty())
        assertEquals(0, beforeBal.compareTo(f.accountDao.getById(DefaultIds.ACC_VIETINBANK)!!.currentBalance))
    }

    @Test
    fun `two identical-amount purchases shortly apart with different balanceAfter are both recorded`() = runTest {
        val f = buildFixture()
        val t0 = 1_766_174_520_000L
        val first = f.processor.process(
            packageName = DefaultIds.PKG_VIETINBANK,
            appLabel = "VietinBank",
            title = "iPay",
            text = "VietinBank:20/12/2025 10:00\nTK:107888445016\nGD:-45,000 VND\nSDC:500,000 VND\nND:Coffee 1",
            postTime = t0,
            allowNetworkRateLookup = false
        )
        val second = f.processor.process(
            packageName = DefaultIds.PKG_VIETINBANK,
            appLabel = "VietinBank",
            title = "iPay",
            text = "VietinBank:20/12/2025 10:00\nTK:107888445016\nGD:-45,000 VND\nSDC:455,000 VND\nND:Coffee 2",
            postTime = t0 + 15_000L,
            allowNetworkRateLookup = false
        )
        assertEquals(RawNotificationStatus.PARSED, first.status)
        assertEquals(RawNotificationStatus.PARSED, second.status)
        assertEquals(2, f.txDao.getActive().size)
        assertEquals(0, BigDecimal("455000").compareTo(f.accountDao.getById(DefaultIds.ACC_VIETINBANK)!!.currentBalance))
    }

    @Test
    fun `unmatched package goes to UNPARSED with suggestion instead of falling back to cash account`() = runTest {
        val f = buildFixture()
        val outcome = f.processor.process(
            packageName = "com.unknown.bank",
            appLabel = "UnknownBank",
            title = "Payment",
            text = "You paid 120,000 VND at Cafe",
            postTime = 1_766_174_520_000L,
            allowNetworkRateLookup = false
        )
        assertEquals(RawNotificationStatus.UNPARSED, outcome.status)
        assertTrue(f.txDao.getActive().isEmpty())
        val raw = f.rawDao.getById(outcome.rawNotificationId)!!
        assertEquals(0, BigDecimal("120000").compareTo(raw.suggestedAmount!!))
        assertEquals("VND", raw.suggestedCurrency)
    }
}
