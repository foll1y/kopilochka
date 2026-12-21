package com.kopilochka.app.data.repository

import androidx.room.withTransaction
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.KopilochkaDatabase
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionSource
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KopilochkaRepository @Inject constructor(
    private val database: KopilochkaDatabase,
    private val exchangeRateRepository: ExchangeRateRepository
) {
    private val accountDao = database.accountDao()
    private val categoryDao = database.categoryDao()
    private val categoryRuleDao = database.categoryRuleDao()
    private val parserRuleDao = database.parserRuleDao()
    private val rawNotificationDao = database.rawNotificationDao()
    private val transactionDao = database.transactionDao()

    fun observeAccounts() = accountDao.observeActive()
    fun observeCategories() = categoryDao.observeActive()
    fun observeCategoryRules() = categoryRuleDao.observeActive()
    fun observeParserRules() = parserRuleDao.observeActive()
    fun observeRawNotifications() = rawNotificationDao.observeRecent()
    fun observeUnparsedCount() = rawNotificationDao.observeUnparsedCount()
    fun observeTransactions() = transactionDao.observeActive()
    fun observeRates() = exchangeRateRepository.ratesFlow

    suspend fun saveTransaction(
        existingId: String?,
        type: TransactionType,
        amount: BigDecimal,
        currency: String,
        accountId: String,
        categoryId: String,
        note: String?,
        merchant: String?,
        timestamp: Long,
        rawNotificationId: String? = null,
        createAutoRulePattern: String? = null,
        learnParserRule: ParserRuleEntity? = null
    ): String {
        val now = System.currentTimeMillis()
        val upperCurrency = currency.uppercase()
        val existing = existingId?.let { transactionDao.getById(it) }
        val snapshot = if (existing != null && existing.originalCurrency.equals(upperCurrency, true)) {
            com.kopilochka.app.domain.currency.RateSnapshot(
                rateToUsdt = existing.rateToUsdt,
                usdtToUsd = existing.usdtToUsd,
                usdtToRub = existing.usdtToRub,
                usdtToVnd = existing.usdtToVnd
            )
        } else {
            exchangeRateRepository.buildRateSnapshotFor(upperCurrency, tryFetchUnknownCrypto = true)
        }

        val id = existing?.id ?: UuidGenerator.newId(timestamp)
        val entity = TransactionEntity(
            id = id,
            type = type.name,
            originalAmount = amount,
            originalCurrency = upperCurrency,
            rateToUsdt = snapshot.rateToUsdt,
            usdtToUsd = snapshot.usdtToUsd,
            usdtToRub = snapshot.usdtToRub,
            usdtToVnd = snapshot.usdtToVnd,
            accountId = accountId,
            categoryId = categoryId,
            merchant = merchant?.trim()?.takeIf { it.isNotEmpty() },
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            timestamp = timestamp,
            source = existing?.source ?: if (rawNotificationId != null) {
                TransactionSource.NOTIFICATION.name
            } else {
                TransactionSource.MANUAL.name
            },
            linkedTransactionId = existing?.linkedTransactionId,
            suggestedLinkTransactionId = existing?.suggestedLinkTransactionId,
            rawNotificationId = existing?.rawNotificationId ?: rawNotificationId,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )

        database.withTransaction {
            // Adjust manual cash/balance accounts when adding/editing manually
            if (existing == null) {
                val account = accountDao.getById(accountId)
                if (account != null && account.trackBalance &&
                    account.defaultCurrency.equals(upperCurrency, true) &&
                    rawNotificationId == null
                ) {
                    val delta = when (type) {
                        TransactionType.EXPENSE -> amount.negate()
                        TransactionType.INCOME -> amount
                        TransactionType.TRANSFER -> BigDecimal.ZERO
                    }
                    accountDao.updateBalance(accountId, account.currentBalance.add(delta), now)
                }
            }

            transactionDao.upsert(entity)

            if (rawNotificationId != null && existing == null) {
                rawNotificationDao.updateStatus(
                    id = rawNotificationId,
                    status = RawNotificationStatus.MANUALLY_HANDLED.name,
                    transactionId = id,
                    updatedAt = now
                )
            }

            if (!createAutoRulePattern.isNullOrBlank() && categoryId != DefaultIds.CAT_UNCATEGORIZED) {
                categoryRuleDao.upsert(
                    CategoryRuleEntity(
                        id = UuidGenerator.newId(now),
                        categoryId = categoryId,
                        pattern = createAutoRulePattern.trim(),
                        isRegex = false,
                        priority = 15,
                        isEnabled = true,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }

            if (learnParserRule != null) {
                parserRuleDao.upsert(learnParserRule)
            }
        }
        return id
    }

    suspend fun autoBindInstalledPackages(installedPackages: Set<String>): Int {
        if (installedPackages.isEmpty()) return 0
        val accounts = accountDao.getActive()
        val now = System.currentTimeMillis()
        var rebound = 0
        for (account in accounts) {
            if (!account.isEnabled) continue
            val currentPkg = account.packageName
            val alreadyInstalled = !currentPkg.isNullOrBlank() && installedPackages.any { it.equals(currentPkg, true) }
            if (alreadyInstalled) continue
            val discovered = com.kopilochka.app.domain.parser.KnownPackages
                .findInstalledAliasFor(account.id, installedPackages) ?: continue
            if (!discovered.equals(currentPkg, ignoreCase = true)) {
                accountDao.upsert(account.copy(packageName = discovered, updatedAt = now))
                rebound++
            }
        }
        return rebound
    }

    suspend fun deleteTransaction(id: String) {
        transactionDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun confirmTransferLink(txIdA: String, txIdB: String) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            transactionDao.markAsLinkedTransfer(txIdA, txIdB, DefaultIds.CAT_TRANSFER, now)
            transactionDao.markAsLinkedTransfer(txIdB, txIdA, DefaultIds.CAT_TRANSFER, now)
        }
    }

    suspend fun dismissTransferSuggestion(txIdA: String, txIdB: String?) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            transactionDao.updateSuggestedLink(txIdA, null, now)
            if (txIdB != null) {
                transactionDao.updateSuggestedLink(txIdB, null, now)
            }
        }
    }

    suspend fun updateAccountBalance(accountId: String, newBalance: BigDecimal) {
        accountDao.updateBalance(accountId, newBalance, System.currentTimeMillis())
    }

    suspend fun upsertAccount(account: AccountEntity) {
        accountDao.upsert(account.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun softDeleteAccount(id: String) {
        accountDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun upsertCategory(category: CategoryEntity) {
        categoryDao.upsert(category.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteCategoryAndReassign(categoryId: String, replacementId: String = DefaultIds.CAT_UNCATEGORIZED) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            transactionDao.reassignCategory(categoryId, replacementId, now)
            categoryRuleDao.reassignCategory(categoryId, replacementId, now)
            categoryDao.softDelete(categoryId, now)
        }
    }

    suspend fun upsertCategoryRule(rule: CategoryRuleEntity) {
        categoryRuleDao.upsert(rule.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteCategoryRule(id: String) {
        categoryRuleDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun upsertParserRule(rule: ParserRuleEntity) {
        parserRuleDao.upsert(rule.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteParserRule(id: String) {
        parserRuleDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun ignoreRawNotification(
        id: String,
        deleteLinkedTransaction: Boolean = true,
        ignoreRule: ParserRuleEntity? = null
    ): Boolean {
        return database.withTransaction {
            val raw = rawNotificationDao.getById(id) ?: return@withTransaction false
            val now = System.currentTimeMillis()
            var deletedTx = false

            if (deleteLinkedTransaction) {
                if (raw.transactionId != null) {
                    if (transactionDao.getById(raw.transactionId) != null) {
                        deletedTx = true
                    }
                    transactionDao.softDelete(raw.transactionId, now)
                }
                val extraDeleted = transactionDao.softDeleteByRawNotificationId(raw.id, now)
                if (extraDeleted > 0) deletedTx = true
            }

            rawNotificationDao.upsert(
                raw.copy(
                    status = RawNotificationStatus.IGNORED.name,
                    transactionId = null,
                    matchedRuleId = ignoreRule?.id ?: raw.matchedRuleId,
                    suggestedType = null,
                    suggestedAmount = null,
                    suggestedCurrency = null,
                    updatedAt = now
                )
            )

            if (ignoreRule != null) {
                parserRuleDao.upsert(ignoreRule)
            }

            deletedTx
        }
    }

    suspend fun markRawNotificationIgnored(id: String) {
        ignoreRawNotification(
            id = id,
            deleteLinkedTransaction = false,
            ignoreRule = null
        )
    }

    suspend fun restoreRawNotificationToUnparsed(id: String) {
        val raw = rawNotificationDao.getById(id) ?: return
        rawNotificationDao.upsert(
            raw.copy(
                status = RawNotificationStatus.UNPARSED.name,
                matchedRuleId = null,
                transactionId = null,
                suggestedType = null,
                suggestedAmount = null,
                suggestedCurrency = null,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteRawNotification(id: String) {
        rawNotificationDao.softDelete(id, System.currentTimeMillis())
    }
}
