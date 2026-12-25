package com.kopilochka.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    suspend fun getActive(): List<AccountEntity>

    @Query("SELECT * FROM accounts")
    suspend fun getAllIncludingDeleted(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE packageName = :packageName AND deletedAt IS NULL AND isEnabled = 1 ORDER BY sortOrder ASC LIMIT 1")
    suspend fun getEnabledByPackage(packageName: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(accounts: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(accounts: List<AccountEntity>)

    @Query("UPDATE accounts SET currentBalance = :balance, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateBalance(id: String, balance: BigDecimal, updatedAt: Long)

    @Query("UPDATE accounts SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    suspend fun getActive(): List<CategoryEntity>

    @Query("SELECT * FROM categories")
    suspend fun getAllIncludingDeleted(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(categories: List<CategoryEntity>)

    @Query("UPDATE categories SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface CategoryRuleDao {
    @Query("SELECT * FROM category_rules WHERE deletedAt IS NULL ORDER BY priority ASC, pattern ASC")
    fun observeActive(): Flow<List<CategoryRuleEntity>>

    @Query("SELECT * FROM category_rules WHERE deletedAt IS NULL AND isEnabled = 1 ORDER BY priority ASC")
    suspend fun getActiveEnabled(): List<CategoryRuleEntity>

    @Query("SELECT * FROM category_rules")
    suspend fun getAllIncludingDeleted(): List<CategoryRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: CategoryRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(rules: List<CategoryRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<CategoryRuleEntity>)

    @Query("UPDATE category_rules SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("UPDATE category_rules SET categoryId = :newCategoryId, updatedAt = :updatedAt WHERE categoryId = :oldCategoryId AND deletedAt IS NULL")
    suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String, updatedAt: Long)

    @Query("DELETE FROM category_rules")
    suspend fun deleteAll()
}

@Dao
interface ParserRuleDao {
    @Query("SELECT * FROM parser_rules WHERE deletedAt IS NULL ORDER BY action DESC, priority ASC, name ASC")
    fun observeActive(): Flow<List<ParserRuleEntity>>

    @Query("SELECT * FROM parser_rules WHERE deletedAt IS NULL ORDER BY priority ASC, name ASC")
    suspend fun getActive(): List<ParserRuleEntity>

    @Query("SELECT * FROM parser_rules WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ParserRuleEntity?

    @Query("SELECT * FROM parser_rules")
    suspend fun getAllIncludingDeleted(): List<ParserRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: ParserRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(rules: List<ParserRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<ParserRuleEntity>)

    @Query("UPDATE parser_rules SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("DELETE FROM parser_rules")
    suspend fun deleteAll()
}

@Dao
interface RawNotificationDao {
    @Query("SELECT * FROM raw_notifications WHERE deletedAt IS NULL ORDER BY postTime DESC LIMIT 500")
    fun observeRecent(): Flow<List<RawNotificationEntity>>

    @Query("SELECT COUNT(*) FROM raw_notifications WHERE deletedAt IS NULL AND status = 'UNPARSED'")
    fun observeUnparsedCount(): Flow<Int>

    @Query("SELECT * FROM raw_notifications WHERE contentHash = :hash AND postTime >= :sinceTime AND deletedAt IS NULL LIMIT 1")
    suspend fun findRecentDuplicate(hash: String, sinceTime: Long): RawNotificationEntity?

    @Query("SELECT * FROM raw_notifications WHERE deletedAt IS NULL AND status = 'UNPARSED' ORDER BY postTime ASC")
    suspend fun getUnparsed(): List<RawNotificationEntity>

    @Query("SELECT * FROM raw_notifications WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RawNotificationEntity?

    @Query("SELECT * FROM raw_notifications")
    suspend fun getAllIncludingDeleted(): List<RawNotificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(notification: RawNotificationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notifications: List<RawNotificationEntity>)

    @Query("UPDATE raw_notifications SET status = :status, transactionId = :transactionId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, transactionId: String?, updatedAt: Long)

    @Query("UPDATE raw_notifications SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("DELETE FROM raw_notifications")
    suspend fun deleteAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY timestamp DESC, createdAt DESC")
    fun observeActive(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY timestamp DESC, createdAt DESC")
    suspend fun getActive(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND timestamp BETWEEN :startMs AND :endMs ORDER BY timestamp DESC")
    fun observeBetween(startMs: Long, endMs: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND id = :id LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND linkedTransactionId IS NULL AND timestamp BETWEEN :startMs AND :endMs")
    suspend fun getUnlinkedCandidatesBetween(startMs: Long, endMs: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND accountId = :accountId AND type = :type AND UPPER(originalCurrency) = UPPER(:currency) AND timestamp BETWEEN :startMs AND :endMs")
    suspend fun findSemanticCandidates(
        accountId: String,
        type: String,
        currency: String,
        startMs: Long,
        endMs: Long
    ): List<TransactionEntity>

    @Query("SELECT * FROM transactions")
    suspend fun getAllIncludingDeleted(): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(transactions: List<TransactionEntity>)

    @Query("UPDATE transactions SET categoryId = :newCategoryId, updatedAt = :updatedAt WHERE categoryId = :oldCategoryId AND deletedAt IS NULL")
    suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String, updatedAt: Long)

    @Query("UPDATE transactions SET suggestedLinkTransactionId = :suggestedId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSuggestedLink(id: String, suggestedId: String?, updatedAt: Long)

    @Query("UPDATE transactions SET type = 'TRANSFER', categoryId = :transferCategoryId, linkedTransactionId = :linkedId, suggestedLinkTransactionId = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markAsLinkedTransfer(id: String, linkedId: String, transferCategoryId: String, updatedAt: Long)

    @Query("SELECT MAX(timestamp) FROM transactions WHERE accountId = :accountId AND deletedAt IS NULL")
    suspend fun getLatestTimestampForAccount(accountId: String): Long?

    @Query("UPDATE transactions SET linkedTransactionId = NULL, updatedAt = :updatedAt WHERE linkedTransactionId = :deletedId AND deletedAt IS NULL")
    suspend fun clearLinkedTransaction(deletedId: String, updatedAt: Long)

    @Query("UPDATE transactions SET suggestedLinkTransactionId = NULL, updatedAt = :updatedAt WHERE suggestedLinkTransactionId = :deletedId AND deletedAt IS NULL")
    suspend fun clearSuggestedLink(deletedId: String, updatedAt: Long)

    @Query("UPDATE transactions SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("UPDATE transactions SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE rawNotificationId = :rawId AND deletedAt IS NULL")
    suspend fun softDeleteByRawNotificationId(rawId: String, deletedAt: Long): Int

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface CounterpartyDao {
    @Query("SELECT * FROM counterparties WHERE deletedAt IS NULL ORDER BY displayName ASC")
    fun observeActive(): Flow<List<CounterpartyEntity>>

    @Query("SELECT * FROM counterparties WHERE deletedAt IS NULL ORDER BY displayName ASC")
    suspend fun getActive(): List<CounterpartyEntity>

    @Query("SELECT * FROM counterparties WHERE accountNumber = :accountNumber AND deletedAt IS NULL LIMIT 1")
    suspend fun getByAccountNumber(accountNumber: String): CounterpartyEntity?

    @Query("SELECT * FROM counterparties")
    suspend fun getAllIncludingDeleted(): List<CounterpartyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CounterpartyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CounterpartyEntity>)

    @Query("UPDATE counterparties SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("UPDATE counterparties SET defaultCategoryId = :newCategoryId, updatedAt = :updatedAt WHERE defaultCategoryId = :oldCategoryId AND deletedAt IS NULL")
    suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String?, updatedAt: Long)

    @Query("DELETE FROM counterparties")
    suspend fun deleteAll()
}

@Dao
interface TransactionRuleDao {
    @Query("SELECT * FROM transaction_rules WHERE deletedAt IS NULL ORDER BY priority ASC, name ASC")
    fun observeActive(): Flow<List<TransactionRuleEntity>>

    @Query("SELECT * FROM transaction_rules WHERE deletedAt IS NULL AND isEnabled = 1 ORDER BY priority ASC")
    suspend fun getActiveEnabled(): List<TransactionRuleEntity>

    @Query("SELECT * FROM transaction_rules")
    suspend fun getAllIncludingDeleted(): List<TransactionRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: TransactionRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<TransactionRuleEntity>)

    @Query("UPDATE transaction_rules SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Long)

    @Query("UPDATE transaction_rules SET setCategoryId = :newCategoryId, updatedAt = :updatedAt WHERE setCategoryId = :oldCategoryId AND deletedAt IS NULL")
    suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String?, updatedAt: Long)

    @Query("DELETE FROM transaction_rules")
    suspend fun deleteAll()
}

@Dao
interface ExchangeRateDao {
    @Query("SELECT * FROM exchange_rates ORDER BY currencyCode ASC")
    fun observeAll(): Flow<List<ExchangeRateEntity>>

    @Query("SELECT * FROM exchange_rates")
    suspend fun getAll(): List<ExchangeRateEntity>

    @Query("SELECT * FROM exchange_rates WHERE currencyCode = :code LIMIT 1")
    suspend fun getByCode(code: String): ExchangeRateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rate: ExchangeRateEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(rates: List<ExchangeRateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rates: List<ExchangeRateEntity>)

    @Query("DELETE FROM exchange_rates")
    suspend fun deleteAll()
}
