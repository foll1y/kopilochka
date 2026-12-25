package com.kopilochka.app.testfakes

import com.kopilochka.app.data.local.SeedEnsure
import com.kopilochka.app.data.local.TransactionRunner
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.CounterpartyDao
import com.kopilochka.app.data.local.dao.ExchangeRateDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import com.kopilochka.app.data.local.dao.TransactionRuleDao
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.data.preferences.UserPreferences
import com.kopilochka.app.data.preferences.UserPreferencesSource
import com.kopilochka.app.data.remote.ExchangeRateApi
import com.kopilochka.app.data.remote.MarketTetherRates
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal

class FakeTransactionRunner : TransactionRunner {
    private val mutex = Mutex()
    override suspend fun <T> runInTransaction(block: suspend () -> T): T = mutex.withLock { block() }
}

class FakeSeedEnsure(var onSeed: suspend (Boolean) -> Unit = {}) : SeedEnsure {
    var calls = 0
    var forceCalls = 0
    override suspend fun ensureSeeded(force: Boolean) {
        calls++
        if (force) forceCalls++
        onSeed(force)
    }
}

class FakeUserPreferencesSource(var prefs: UserPreferences = UserPreferences()) : UserPreferencesSource {
    override suspend fun current(): UserPreferences = prefs
}

class FakeExchangeRateApi : ExchangeRateApi {
    var bybitP2pVnd: BigDecimal? = BigDecimal("26000")
    var htxP2pRub: BigDecimal? = BigDecimal("85")
    var coinGeckoTether: MarketTetherRates? = null
    var openErUsd: MarketTetherRates? = null
    var binanceSpots: Map<String, BigDecimal> = emptyMap()
    var bybitSpots: Map<String, BigDecimal> = emptyMap()
    var coinGeckoSpots: Map<String, BigDecimal> = emptyMap()
    var singleCryptoPrice: BigDecimal? = null

    var coinGeckoTetherCalls = 0
    var openErCalls = 0

    override suspend fun fetchBybitP2pUsdtVnd(): BigDecimal? = bybitP2pVnd
    override suspend fun fetchHtxP2pUsdtRub(): BigDecimal? = htxP2pRub
    override suspend fun fetchCoinGeckoTether(): MarketTetherRates? {
        coinGeckoTetherCalls++
        return coinGeckoTether
    }
    override suspend fun fetchOpenErApiUsd(): MarketTetherRates? {
        openErCalls++
        return openErUsd
    }
    override suspend fun fetchBinanceSpotTickers(symbols: List<String>): Map<String, BigDecimal> =
        binanceSpots.filterKeys { it in symbols }
    override suspend fun fetchBybitSpotTickers(symbols: List<String>): Map<String, BigDecimal> =
        bybitSpots.filterKeys { it in symbols }
    override suspend fun fetchCoinGeckoSpotTickers(symbols: List<String>): Map<String, BigDecimal> =
        coinGeckoSpots.filterKeys { it in symbols }
    override suspend fun fetchSingleCryptoUsdtPrice(symbol: String): BigDecimal? = singleCryptoPrice
}

class InMemoryAccountDao(initial: List<AccountEntity> = emptyList()) : AccountDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeActive(): Flow<List<AccountEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedBy { it.sortOrder } }
    override suspend fun getActive(): List<AccountEntity> =
        items.value.values.filter { it.deletedAt == null }.sortedBy { it.sortOrder }
    override suspend fun getAllIncludingDeleted(): List<AccountEntity> = items.value.values.toList()
    override suspend fun getById(id: String): AccountEntity? = items.value[id]
    override suspend fun getEnabledByPackage(packageName: String): AccountEntity? =
        items.value.values.firstOrNull { it.packageName == packageName && it.deletedAt == null && it.isEnabled }
    override suspend fun upsert(account: AccountEntity) { items.value = items.value + (account.id to account) }
    override suspend fun insertIgnoreAll(accounts: List<AccountEntity>) {
        val m = items.value.toMutableMap()
        accounts.forEach { if (it.id !in m) m[it.id] = it }
        items.value = m
    }
    override suspend fun upsertAll(accounts: List<AccountEntity>) {
        val m = items.value.toMutableMap()
        accounts.forEach { m[it.id] = it }
        items.value = m
    }
    override suspend fun updateBalance(id: String, balance: BigDecimal, updatedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(currentBalance = balance, updatedAt = updatedAt))
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryCategoryDao(initial: List<CategoryEntity> = emptyList()) : CategoryDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeActive(): Flow<List<CategoryEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedBy { it.sortOrder } }
    override suspend fun getActive(): List<CategoryEntity> = items.value.values.filter { it.deletedAt == null }
    override suspend fun getAllIncludingDeleted(): List<CategoryEntity> = items.value.values.toList()
    override suspend fun getById(id: String): CategoryEntity? = items.value[id]
    override suspend fun upsert(category: CategoryEntity) { items.value = items.value + (category.id to category) }
    override suspend fun insertIgnoreAll(categories: List<CategoryEntity>) {
        val m = items.value.toMutableMap()
        categories.forEach { if (it.id !in m) m[it.id] = it }
        items.value = m
    }
    override suspend fun upsertAll(categories: List<CategoryEntity>) {
        val m = items.value.toMutableMap()
        categories.forEach { m[it.id] = it }
        items.value = m
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryCategoryRuleDao(initial: List<CategoryRuleEntity> = emptyList()) : CategoryRuleDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeActive(): Flow<List<CategoryRuleEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedBy { it.priority } }
    override suspend fun getActiveEnabled(): List<CategoryRuleEntity> =
        items.value.values.filter { it.deletedAt == null && it.isEnabled }.sortedBy { it.priority }
    override suspend fun getAllIncludingDeleted(): List<CategoryRuleEntity> = items.value.values.toList()
    override suspend fun upsert(rule: CategoryRuleEntity) { items.value = items.value + (rule.id to rule) }
    override suspend fun insertIgnoreAll(rules: List<CategoryRuleEntity>) {
        val m = items.value.toMutableMap()
        rules.forEach { if (it.id !in m) m[it.id] = it }
        items.value = m
    }
    override suspend fun upsertAll(rules: List<CategoryRuleEntity>) {
        val m = items.value.toMutableMap()
        rules.forEach { m[it.id] = it }
        items.value = m
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String, updatedAt: Long) {
        items.value = items.value.mapValues { (_, r) ->
            if (r.categoryId == oldCategoryId && r.deletedAt == null) r.copy(categoryId = newCategoryId, updatedAt = updatedAt) else r
        }
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryParserRuleDao(initial: List<ParserRuleEntity> = emptyList()) : ParserRuleDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeActive(): Flow<List<ParserRuleEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedBy { it.priority } }
    override suspend fun getActive(): List<ParserRuleEntity> =
        items.value.values.filter { it.deletedAt == null }.sortedBy { it.priority }
    override suspend fun getById(id: String): ParserRuleEntity? = items.value[id]
    override suspend fun getAllIncludingDeleted(): List<ParserRuleEntity> = items.value.values.toList()
    override suspend fun upsert(rule: ParserRuleEntity) { items.value = items.value + (rule.id to rule) }
    override suspend fun insertIgnoreAll(rules: List<ParserRuleEntity>) {
        val m = items.value.toMutableMap()
        rules.forEach { if (it.id !in m) m[it.id] = it }
        items.value = m
    }
    override suspend fun upsertAll(rules: List<ParserRuleEntity>) {
        val m = items.value.toMutableMap()
        rules.forEach { m[it.id] = it }
        items.value = m
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryRawNotificationDao(initial: List<RawNotificationEntity> = emptyList()) : RawNotificationDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeRecent(): Flow<List<RawNotificationEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedByDescending { it.postTime } }
    override fun observeUnparsedCount(): Flow<Int> =
        items.map { m -> m.values.count { it.deletedAt == null && it.status == "UNPARSED" } }
    override suspend fun findRecentDuplicate(hash: String, sinceTime: Long): RawNotificationEntity? =
        items.value.values.firstOrNull { it.contentHash == hash && it.postTime >= sinceTime && it.deletedAt == null }
    override suspend fun getUnparsed(): List<RawNotificationEntity> =
        items.value.values.filter { it.deletedAt == null && it.status == "UNPARSED" }.sortedBy { it.postTime }
    override suspend fun getById(id: String): RawNotificationEntity? = items.value[id]
    override suspend fun getAllIncludingDeleted(): List<RawNotificationEntity> = items.value.values.toList()
    override suspend fun upsert(notification: RawNotificationEntity) { items.value = items.value + (notification.id to notification) }
    override suspend fun upsertAll(notifications: List<RawNotificationEntity>) {
        val m = items.value.toMutableMap()
        notifications.forEach { m[it.id] = it }
        items.value = m
    }
    override suspend fun updateStatus(id: String, status: String, transactionId: String?, updatedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(status = status, transactionId = transactionId, updatedAt = updatedAt))
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryTransactionDao(initial: List<TransactionEntity> = emptyList()) : TransactionDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeActive(): Flow<List<TransactionEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedByDescending { it.timestamp } }
    override suspend fun getActive(): List<TransactionEntity> =
        items.value.values.filter { it.deletedAt == null }.sortedByDescending { it.timestamp }
    override fun observeBetween(startMs: Long, endMs: Long): Flow<List<TransactionEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null && it.timestamp in startMs..endMs }.sortedByDescending { it.timestamp } }
    override suspend fun getById(id: String): TransactionEntity? =
        items.value[id]?.takeIf { it.deletedAt == null }
    override suspend fun getUnlinkedCandidatesBetween(startMs: Long, endMs: Long): List<TransactionEntity> =
        items.value.values.filter { it.deletedAt == null && it.linkedTransactionId == null && it.timestamp in startMs..endMs }
    override suspend fun findSemanticCandidates(
        accountId: String,
        type: String,
        currency: String,
        startMs: Long,
        endMs: Long
    ): List<TransactionEntity> = items.value.values.filter {
        it.deletedAt == null &&
            it.accountId == accountId &&
            it.type == type &&
            it.originalCurrency.equals(currency, true) &&
            it.timestamp in startMs..endMs
    }
    override suspend fun getAllIncludingDeleted(): List<TransactionEntity> = items.value.values.toList()
    override suspend fun upsert(transaction: TransactionEntity) { items.value = items.value + (transaction.id to transaction) }
    override suspend fun upsertAll(transactions: List<TransactionEntity>) {
        val m = items.value.toMutableMap()
        transactions.forEach { m[it.id] = it }
        items.value = m
    }
    override suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String, updatedAt: Long) {
        items.value = items.value.mapValues { (_, t) ->
            if (t.categoryId == oldCategoryId && t.deletedAt == null) t.copy(categoryId = newCategoryId, updatedAt = updatedAt) else t
        }
    }
    override suspend fun updateSuggestedLink(id: String, suggestedId: String?, updatedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(suggestedLinkTransactionId = suggestedId, updatedAt = updatedAt))
    }
    override suspend fun markAsLinkedTransfer(id: String, linkedId: String, transferCategoryId: String, updatedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(
            type = "TRANSFER",
            categoryId = transferCategoryId,
            linkedTransactionId = linkedId,
            suggestedLinkTransactionId = null,
            updatedAt = updatedAt
        ))
    }
    override suspend fun getLatestTimestampForAccount(accountId: String): Long? =
        items.value.values.filter { it.accountId == accountId && it.deletedAt == null }.maxOfOrNull { it.timestamp }
    override suspend fun clearLinkedTransaction(deletedId: String, updatedAt: Long) {
        items.value = items.value.mapValues { (_, t) ->
            if (t.linkedTransactionId == deletedId && t.deletedAt == null) t.copy(linkedTransactionId = null, updatedAt = updatedAt) else t
        }
    }
    override suspend fun clearSuggestedLink(deletedId: String, updatedAt: Long) {
        items.value = items.value.mapValues { (_, t) ->
            if (t.suggestedLinkTransactionId == deletedId && t.deletedAt == null) t.copy(suggestedLinkTransactionId = null, updatedAt = updatedAt) else t
        }
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun softDeleteByRawNotificationId(rawId: String, deletedAt: Long): Int {
        var count = 0
        items.value = items.value.mapValues { (_, t) ->
            if (t.rawNotificationId == rawId && t.deletedAt == null) {
                count++
                t.copy(deletedAt = deletedAt, updatedAt = deletedAt)
            } else t
        }
        return count
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryCounterpartyDao(initial: List<CounterpartyEntity> = emptyList()) : CounterpartyDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeActive(): Flow<List<CounterpartyEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedBy { it.displayName } }
    override suspend fun getActive(): List<CounterpartyEntity> =
        items.value.values.filter { it.deletedAt == null }.sortedBy { it.displayName }
    override suspend fun getByAccountNumber(accountNumber: String): CounterpartyEntity? =
        items.value.values.firstOrNull { it.accountNumber == accountNumber && it.deletedAt == null }
    override suspend fun getAllIncludingDeleted(): List<CounterpartyEntity> = items.value.values.toList()
    override suspend fun upsert(item: CounterpartyEntity) { items.value = items.value + (item.id to item) }
    override suspend fun upsertAll(items: List<CounterpartyEntity>) {
        val m = this.items.value.toMutableMap()
        items.forEach { m[it.id] = it }
        this.items.value = m
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String?, updatedAt: Long) {
        items.value = items.value.mapValues { (_, cp) ->
            if (cp.defaultCategoryId == oldCategoryId && cp.deletedAt == null) {
                cp.copy(defaultCategoryId = newCategoryId, updatedAt = updatedAt)
            } else cp
        }
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryTransactionRuleDao(initial: List<TransactionRuleEntity> = emptyList()) : TransactionRuleDao {
    private val items = MutableStateFlow(initial.associateBy { it.id })
    override fun observeActive(): Flow<List<TransactionRuleEntity>> =
        items.map { m -> m.values.filter { it.deletedAt == null }.sortedBy { it.priority } }
    override suspend fun getActiveEnabled(): List<TransactionRuleEntity> =
        items.value.values.filter { it.deletedAt == null && it.isEnabled }.sortedBy { it.priority }
    override suspend fun getAllIncludingDeleted(): List<TransactionRuleEntity> = items.value.values.toList()
    override suspend fun upsert(rule: TransactionRuleEntity) { items.value = items.value + (rule.id to rule) }
    override suspend fun upsertAll(rules: List<TransactionRuleEntity>) {
        val m = items.value.toMutableMap()
        rules.forEach { m[it.id] = it }
        items.value = m
    }
    override suspend fun softDelete(id: String, deletedAt: Long) {
        val existing = items.value[id] ?: return
        items.value = items.value + (id to existing.copy(deletedAt = deletedAt, updatedAt = deletedAt))
    }
    override suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String?, updatedAt: Long) {
        items.value = items.value.mapValues { (_, r) ->
            if (r.setCategoryId == oldCategoryId && r.deletedAt == null) {
                r.copy(setCategoryId = newCategoryId, updatedAt = updatedAt)
            } else r
        }
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}

class InMemoryExchangeRateDao(initial: List<ExchangeRateEntity> = emptyList()) : ExchangeRateDao {
    private val items = MutableStateFlow(initial.associateBy { it.currencyCode.uppercase() })
    override fun observeAll(): Flow<List<ExchangeRateEntity>> = items.map { it.values.toList() }
    override suspend fun getAll(): List<ExchangeRateEntity> = items.value.values.toList()
    override suspend fun getByCode(code: String): ExchangeRateEntity? = items.value[code.uppercase()]
    override suspend fun upsert(rate: ExchangeRateEntity) { items.value = items.value + (rate.currencyCode.uppercase() to rate) }
    override suspend fun insertIgnoreAll(rates: List<ExchangeRateEntity>) {
        val m = items.value.toMutableMap()
        rates.forEach {
            val k = it.currencyCode.uppercase()
            if (k !in m) m[k] = it
        }
        items.value = m
    }
    override suspend fun upsertAll(rates: List<ExchangeRateEntity>) {
        val m = items.value.toMutableMap()
        rates.forEach { m[it.currencyCode.uppercase()] = it }
        items.value = m
    }
    override suspend fun deleteAll() { items.value = emptyMap() }
}
