package com.kopilochka.app.data.repository

import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.TransactionRunner
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.CounterpartyDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import com.kopilochka.app.data.local.dao.TransactionRuleDao
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.domain.merchant.CleanedMerchantResult
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionSource
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import com.kopilochka.app.domain.rules.RetroactiveMatch
import com.kopilochka.app.domain.rules.TransactionRuleEngine
import com.kopilochka.app.domain.rules.TransactionRuleInput
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KopilochkaRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val categoryDao: CategoryDao,
    private val categoryRuleDao: CategoryRuleDao,
    private val parserRuleDao: ParserRuleDao,
    private val rawNotificationDao: RawNotificationDao,
    private val transactionDao: TransactionDao,
    private val counterpartyDao: CounterpartyDao,
    private val transactionRuleDao: TransactionRuleDao,
    private val transactionRunner: TransactionRunner,
    private val exchangeRateRepository: ExchangeRateRepository
) {
    fun observeAccounts() = accountDao.observeActive()
    fun observeCategories() = categoryDao.observeActive()
    fun observeCategoryRules() = categoryRuleDao.observeActive()
    fun observeParserRules() = parserRuleDao.observeActive()
    fun observeRawNotifications() = rawNotificationDao.observeRecent()
    fun observeUnparsedCount() = rawNotificationDao.observeUnparsedCount()
    fun observeTransactions() = transactionDao.observeActive()
    fun observeTransactionsBetween(startMs: Long, endMs: Long) = transactionDao.observeBetween(startMs, endMs)
    fun observeCounterparties() = counterpartyDao.observeActive()
    fun observeTransactionRules() = transactionRuleDao.observeActive()
    fun observeRates() = exchangeRateRepository.ratesFlow

    suspend fun getActiveTransactions() = transactionDao.getActive()
    suspend fun getTransactionById(id: String) = transactionDao.getById(id)

    private fun balanceDelta(type: String, amount: BigDecimal): BigDecimal = when (type) {
        TransactionType.EXPENSE.name -> amount.negate()
        TransactionType.INCOME.name -> amount
        else -> BigDecimal.ZERO
    }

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
        learnParserRule: ParserRuleEntity? = null,
        counterpartyAccount: String? = null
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
        val normalizedCpAccount = MerchantCleaner.normalizeAccountNumber(counterpartyAccount)
            ?: existing?.counterpartyAccount
            ?: if (existing == null && rawNotificationId != null) {
                MerchantCleaner.extractCounterpartyAccount(
                    note = note,
                    merchant = merchant,
                    ownAccountNumber = accountDao.getById(accountId)?.accountNumber
                )
            } else {
                null
            }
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
            counterpartyAccount = normalizedCpAccount,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )

        transactionRunner.runInTransaction {
            if (existing == null) {
                val account = accountDao.getById(accountId)
                if (account != null && account.trackBalance &&
                    account.defaultCurrency.equals(upperCurrency, true) &&
                    rawNotificationId == null
                ) {
                    val delta = balanceDelta(type.name, amount)
                    if (delta.compareTo(BigDecimal.ZERO) != 0) {
                        accountDao.updateBalance(accountId, account.currentBalance.add(delta), now)
                    }
                }
            } else {
                val oldAccount = accountDao.getById(existing.accountId)
                val newAccount = if (existing.accountId == accountId) oldAccount else accountDao.getById(accountId)

                val oldApplies = shouldAdjustTrackedBalance(oldAccount, existing.originalCurrency, existing.timestamp)
                val newApplies = shouldAdjustTrackedBalance(newAccount, upperCurrency, timestamp)

                val oldDelta = if (oldApplies) balanceDelta(existing.type, existing.originalAmount) else BigDecimal.ZERO
                val newDelta = if (newApplies) balanceDelta(type.name, amount) else BigDecimal.ZERO

                if (existing.accountId == accountId) {
                    val netChange = newDelta.subtract(oldDelta)
                    if (netChange.compareTo(BigDecimal.ZERO) != 0 && oldAccount != null) {
                        accountDao.updateBalance(accountId, oldAccount.currentBalance.add(netChange), now)
                    }
                } else {
                    if (oldApplies && oldAccount != null && oldDelta.compareTo(BigDecimal.ZERO) != 0) {
                        accountDao.updateBalance(oldAccount.id, oldAccount.currentBalance.subtract(oldDelta), now)
                    }
                    if (newApplies && newAccount != null && newDelta.compareTo(BigDecimal.ZERO) != 0) {
                        accountDao.updateBalance(newAccount.id, newAccount.currentBalance.add(newDelta), now)
                    }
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

    private suspend fun shouldAdjustTrackedBalance(
        account: AccountEntity?,
        currency: String,
        txTimestamp: Long
    ): Boolean {
        if (account == null || !account.trackBalance) return false
        if (!account.defaultCurrency.equals(currency, ignoreCase = true)) return false
        if (account.sourceType.equals("BANK", ignoreCase = true)) {
            val latestTs = transactionDao.getLatestTimestampForAccount(account.id)
            if (latestTs != null && latestTs > txTimestamp) {
                return false
            }
        }
        return true
    }

    private suspend fun softDeleteTransactionInternal(id: String, now: Long): Boolean {
        val tx = transactionDao.getById(id) ?: return false
        val account = accountDao.getById(tx.accountId)
        if (shouldAdjustTrackedBalance(account, tx.originalCurrency, tx.timestamp) && account != null) {
            val delta = balanceDelta(tx.type, tx.originalAmount)
            if (delta.compareTo(BigDecimal.ZERO) != 0) {
                accountDao.updateBalance(account.id, account.currentBalance.subtract(delta), now)
            }
        }
        transactionDao.clearLinkedTransaction(id, now)
        transactionDao.clearSuggestedLink(id, now)
        transactionDao.softDelete(id, now)
        return true
    }

    suspend fun deleteTransaction(id: String) {
        val now = System.currentTimeMillis()
        transactionRunner.runInTransaction {
            softDeleteTransactionInternal(id, now)
        }
    }

    suspend fun confirmTransferLink(txIdA: String, txIdB: String) {
        val now = System.currentTimeMillis()
        transactionRunner.runInTransaction {
            transactionDao.markAsLinkedTransfer(txIdA, txIdB, DefaultIds.CAT_TRANSFER, now)
            transactionDao.markAsLinkedTransfer(txIdB, txIdA, DefaultIds.CAT_TRANSFER, now)
        }
    }

    suspend fun dismissTransferSuggestion(txIdA: String, txIdB: String?) {
        val now = System.currentTimeMillis()
        transactionRunner.runInTransaction {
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
        transactionRunner.runInTransaction {
            transactionDao.reassignCategory(categoryId, replacementId, now)
            categoryRuleDao.reassignCategory(categoryId, replacementId, now)
            counterpartyDao.reassignCategory(categoryId, null, now)
            transactionRuleDao.reassignCategory(categoryId, null, now)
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

    suspend fun upsertCounterparty(item: CounterpartyEntity): CounterpartyEntity {
        val now = System.currentTimeMillis()
        val normalizedAcc = MerchantCleaner.normalizeAccountNumber(item.accountNumber)
        val normalizedKw = item.matchKeyword?.trim()?.takeIf { it.isNotEmpty() }
        val sanitized = item.copy(
            displayName = item.displayName.trim(),
            accountNumber = normalizedAcc,
            matchKeyword = normalizedKw,
            defaultCategoryId = item.defaultCategoryId?.takeIf { it.isNotBlank() },
            defaultType = item.defaultType?.takeIf { it.isNotBlank() },
            note = item.note?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = now
        )
        return transactionRunner.runInTransaction {
            val existingByAcc = normalizedAcc?.let { counterpartyDao.getByAccountNumber(it) }
            val toSave = if (existingByAcc != null && existingByAcc.id != sanitized.id) {
                sanitized.copy(id = existingByAcc.id, createdAt = existingByAcc.createdAt)
            } else {
                sanitized
            }
            counterpartyDao.upsert(toSave)
            toSave
        }
    }

    suspend fun deleteCounterparty(id: String) {
        counterpartyDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun upsertTransactionRule(rule: TransactionRuleEntity) {
        val now = System.currentTimeMillis()
        val sanitized = rule.copy(
            name = rule.name.trim(),
            textContains = rule.textContains?.trim()?.takeIf { it.isNotEmpty() },
            counterpartyAccount = MerchantCleaner.normalizeAccountNumber(rule.counterpartyAccount),
            sourceAccountId = rule.sourceAccountId?.takeIf { it.isNotBlank() },
            matchType = rule.matchType?.takeIf { it.isNotBlank() },
            currency = rule.currency?.trim()?.uppercase()?.takeIf { it.isNotEmpty() },
            setMerchant = rule.setMerchant?.trim()?.takeIf { it.isNotEmpty() },
            setCategoryId = rule.setCategoryId?.takeIf { it.isNotBlank() },
            setType = rule.setType?.takeIf { it.isNotBlank() },
            updatedAt = now
        )
        transactionRuleDao.upsert(sanitized)
    }

    suspend fun deleteTransactionRule(id: String) {
        transactionRuleDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun applyRetroactiveMatches(matches: List<RetroactiveMatch>): Int {
        if (matches.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var affected = 0
        transactionRunner.runInTransaction {
            for (match in matches) {
                if (match.willDelete) {
                    val tx = transactionDao.getById(match.transaction.id) ?: continue
                    if (softDeleteTransactionInternal(tx.id, now)) {
                        tx.rawNotificationId?.let { rawId ->
                            rawNotificationDao.updateStatus(
                                id = rawId,
                                status = RawNotificationStatus.IGNORED.name,
                                transactionId = null,
                                updatedAt = now
                            )
                        }
                        affected++
                    }
                    continue
                }

                val tx = transactionDao.getById(match.transaction.id) ?: continue
                val updated = tx.copy(
                    merchant = match.newMerchant?.trim()?.takeIf { it.isNotEmpty() } ?: tx.merchant,
                    categoryId = match.newCategoryId?.takeIf { it.isNotBlank() } ?: tx.categoryId,
                    type = match.newType?.name ?: tx.type,
                    updatedAt = now
                )
                if (updated.merchant == tx.merchant &&
                    updated.categoryId == tx.categoryId &&
                    updated.type == tx.type
                ) {
                    continue
                }

                if (updated.type != tx.type) {
                    val account = accountDao.getById(tx.accountId)
                    val shouldAdjustBalance = account != null &&
                        account.trackBalance &&
                        account.defaultCurrency.equals(tx.originalCurrency, true) &&
                        (tx.source == TransactionSource.MANUAL.name ||
                            (tx.type != TransactionType.TRANSFER.name && updated.type != TransactionType.TRANSFER.name))
                    if (shouldAdjustBalance) {
                        val oldDelta = balanceDelta(tx.type, tx.originalAmount)
                        val newDelta = balanceDelta(updated.type, updated.originalAmount)
                        val net = newDelta.subtract(oldDelta)
                        if (net.compareTo(BigDecimal.ZERO) != 0) {
                            accountDao.updateBalance(account.id, account.currentBalance.add(net), now)
                        }
                    }
                }
                transactionDao.upsert(updated)
                affected++
            }
        }
        return affected
    }

    suspend fun previewLegacyMerchantCleanup(): List<Pair<TransactionEntity, CleanedMerchantResult>> {
        val txs = transactionDao.getActive().filter { it.source == TransactionSource.NOTIFICATION.name }
        if (txs.isEmpty()) return emptyList()
        val accountsById = accountDao.getActive().associateBy { it.id }
        val counterparties = counterpartyDao.getActive()
        val nonIgnoreRules = transactionRuleDao.getActiveEnabled().filter { !it.actionIgnore }
        val results = mutableListOf<Pair<TransactionEntity, CleanedMerchantResult>>()

        for (tx in txs) {
            if (tx.note.isNullOrBlank() && tx.merchant.isNullOrBlank()) continue
            val account = accountsById[tx.accountId]
            val cleaned = MerchantCleaner.analyze(
                rawNote = tx.note,
                rawTitle = null,
                rawText = tx.note,
                ownAccountNumber = account?.accountNumber,
                fallbackAccountName = account?.name ?: "Операция"
            )
            val txType = runCatching { TransactionType.valueOf(tx.type) }.getOrDefault(TransactionType.EXPENSE)
            val ruleEval = TransactionRuleEngine.evaluate(
                input = TransactionRuleInput(
                    rawText = listOfNotNull(tx.merchant, tx.note).joinToString(" "),
                    merchant = cleaned.merchant,
                    note = tx.note,
                    counterpartyAccount = tx.counterpartyAccount ?: cleaned.counterpartyAccount,
                    accountCandidates = cleaned.allAccountCandidates,
                    sourceAccountId = tx.accountId,
                    type = txType,
                    amount = tx.originalAmount,
                    currency = tx.originalCurrency
                ),
                rules = nonIgnoreRules,
                counterparties = counterparties
            )
            val targetMerchant = ruleEval.merchant ?: cleaned.merchant
            val targetAccount = tx.counterpartyAccount ?: cleaned.counterpartyAccount
            val changedMerchant = targetMerchant != tx.merchant &&
                (cleaned.cleanKeyword != null || ruleEval.merchant != null || (tx.merchant != null && tx.merchant.contains(Regex("""\d{6,}"""))))
            val changedAccount = tx.counterpartyAccount == null && targetAccount != null
            if (changedMerchant || changedAccount) {
                results += tx to cleaned.copy(
                    merchant = if (changedMerchant) targetMerchant else (tx.merchant ?: targetMerchant),
                    counterpartyAccount = targetAccount
                )
            }
        }
        return results
    }

    suspend fun applyLegacyMerchantCleanup(): Int {
        val candidates = previewLegacyMerchantCleanup()
        if (candidates.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var updatedCount = 0
        transactionRunner.runInTransaction {
            val counterparties = counterpartyDao.getActive()
            val nonIgnoreRules = transactionRuleDao.getActiveEnabled().filter { !it.actionIgnore }
            for ((tx, cleaned) in candidates) {
                val current = transactionDao.getById(tx.id) ?: continue
                val txType = runCatching { TransactionType.valueOf(current.type) }.getOrDefault(TransactionType.EXPENSE)
                val eval = TransactionRuleEngine.evaluate(
                    input = TransactionRuleInput(
                        rawText = listOfNotNull(current.merchant, current.note).joinToString(" "),
                        merchant = cleaned.merchant,
                        note = current.note,
                        counterpartyAccount = cleaned.counterpartyAccount,
                        accountCandidates = cleaned.allAccountCandidates,
                        sourceAccountId = current.accountId,
                        type = txType,
                        amount = current.originalAmount,
                        currency = current.originalCurrency
                    ),
                    rules = nonIgnoreRules,
                    counterparties = counterparties
                )
                val nextCategoryId = eval.categoryId ?: current.categoryId
                val updated = current.copy(
                    merchant = cleaned.merchant,
                    counterpartyAccount = current.counterpartyAccount ?: cleaned.counterpartyAccount,
                    categoryId = nextCategoryId,
                    updatedAt = now
                )
                if (updated != current) {
                    transactionDao.upsert(updated)
                    updatedCount++
                }
            }
        }
        return updatedCount
    }

    suspend fun ignoreRawNotification(
        id: String,
        deleteLinkedTransaction: Boolean = true,
        ignoreRule: ParserRuleEntity? = null
    ): Boolean {
        return transactionRunner.runInTransaction {
            val raw = rawNotificationDao.getById(id) ?: return@runInTransaction false
            val now = System.currentTimeMillis()
            var deletedTx = false

            if (deleteLinkedTransaction) {
                if (raw.transactionId != null && softDeleteTransactionInternal(raw.transactionId, now)) {
                    deletedTx = true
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
