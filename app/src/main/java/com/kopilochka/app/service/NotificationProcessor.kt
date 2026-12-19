package com.kopilochka.app.service

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.repository.ExchangeRateRepository
import com.kopilochka.app.domain.category.CategoryAutoMatcher
import com.kopilochka.app.domain.model.AccountSourceType
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionSource
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import com.kopilochka.app.domain.parser.KnownPackages
import com.kopilochka.app.domain.parser.NotificationParserEngine
import com.kopilochka.app.domain.parser.ParseResult
import com.kopilochka.app.domain.transfer.P2pTransferDetector
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class ProcessingOutcome(
    val status: RawNotificationStatus,
    val rawNotificationId: String,
    val transactionId: String? = null,
    val matchedRuleName: String? = null,
    val suggestedTransferLinkId: String? = null,
    val message: String
)

data class ReparseSummary(
    val totalChecked: Int,
    val newlyParsed: Int,
    val newlyIgnored: Int,
    val newlySuggested: Int
)

@Singleton
class NotificationProcessor @Inject constructor(
    private val databaseSeeder: DatabaseSeeder,
    private val accountDao: AccountDao,
    private val categoryRuleDao: CategoryRuleDao,
    private val parserRuleDao: ParserRuleDao,
    private val rawNotificationDao: RawNotificationDao,
    private val transactionDao: TransactionDao,
    private val exchangeRateRepository: ExchangeRateRepository
) {
    private val parserEngine = NotificationParserEngine()
    private val categoryMatcher = CategoryAutoMatcher()
    private val p2pDetector = P2pTransferDetector()

    suspend fun process(
        packageName: String,
        appLabel: String,
        title: String,
        text: String,
        postTime: Long = System.currentTimeMillis(),
        allowNetworkRateLookup: Boolean = true
    ): ProcessingOutcome {
        databaseSeeder.ensureSeeded()
        val now = System.currentTimeMillis()
        val contentHash = computeHash(packageName, title, text)
        val rawId = UuidGenerator.newId(now)

        // 1. Exact hash deduplication within 60-second window
        val duplicate = rawNotificationDao.findRecentDuplicate(
            hash = contentHash,
            sinceTime = postTime - DEDUP_WINDOW_MS
        )
        if (duplicate != null) {
            rawNotificationDao.upsert(
                RawNotificationEntity(
                    id = rawId,
                    packageName = packageName,
                    appLabel = appLabel,
                    title = title,
                    text = text,
                    postTime = postTime,
                    contentHash = contentHash,
                    status = RawNotificationStatus.DUPLICATE.name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            return ProcessingOutcome(
                status = RawNotificationStatus.DUPLICATE,
                rawNotificationId = rawId,
                message = "Дубликат пропущен"
            )
        }

        // 2. Run parser rules (+ Level 2 heuristic fallback)
        val rules = parserRuleDao.getActive()
        val parseResult = parserEngine.parse(
            packageName = packageName,
            title = title,
            text = text,
            rules = rules
        )

        val rawBase = RawNotificationEntity(
            id = rawId,
            packageName = packageName,
            appLabel = appLabel,
            title = title,
            text = text,
            postTime = postTime,
            contentHash = contentHash,
            status = RawNotificationStatus.UNPARSED.name,
            createdAt = now,
            updatedAt = now
        )

        return applyParseResult(
            raw = rawBase,
            parseResult = parseResult,
            now = now,
            allowNetworkRateLookup = allowNetworkRateLookup
        )
    }

    suspend fun reparseUnparsedNotifications(allowNetworkRateLookup: Boolean = false): ReparseSummary {
        databaseSeeder.ensureSeeded()
        val rules = parserRuleDao.getActive()
        val unparsedList = rawNotificationDao.getUnparsed()
        val now = System.currentTimeMillis()

        var newlyParsed = 0
        var newlyIgnored = 0
        var newlySuggested = 0

        for (raw in unparsedList) {
            val parseResult = parserEngine.parse(
                packageName = raw.packageName,
                title = raw.title,
                text = raw.text,
                rules = rules
            )
            val outcome = applyParseResult(
                raw = raw,
                parseResult = parseResult,
                now = now,
                allowNetworkRateLookup = allowNetworkRateLookup
            )
            when (outcome.status) {
                RawNotificationStatus.PARSED -> newlyParsed++
                RawNotificationStatus.IGNORED, RawNotificationStatus.DUPLICATE -> newlyIgnored++
                RawNotificationStatus.UNPARSED -> {
                    if (parseResult is ParseResult.Suggested) newlySuggested++
                }
                else -> Unit
            }
        }

        return ReparseSummary(
            totalChecked = unparsedList.size,
            newlyParsed = newlyParsed,
            newlyIgnored = newlyIgnored,
            newlySuggested = newlySuggested
        )
    }

    private suspend fun applyParseResult(
        raw: RawNotificationEntity,
        parseResult: ParseResult,
        now: Long,
        allowNetworkRateLookup: Boolean
    ): ProcessingOutcome {
        return when (parseResult) {
            is ParseResult.Ignored -> {
                rawNotificationDao.upsert(
                    raw.copy(
                        status = RawNotificationStatus.IGNORED.name,
                        matchedRuleId = parseResult.ruleId,
                        suggestedType = null,
                        suggestedAmount = null,
                        suggestedCurrency = null,
                        updatedAt = now
                    )
                )
                ProcessingOutcome(
                    status = RawNotificationStatus.IGNORED,
                    rawNotificationId = raw.id,
                    matchedRuleName = parseResult.ruleName,
                    message = "Игнорировано: ${parseResult.ruleName}"
                )
            }

            is ParseResult.Suggested -> {
                rawNotificationDao.upsert(
                    raw.copy(
                        status = RawNotificationStatus.UNPARSED.name,
                        suggestedType = parseResult.type.name,
                        suggestedAmount = parseResult.amount,
                        suggestedCurrency = parseResult.currency,
                        updatedAt = now
                    )
                )
                ProcessingOutcome(
                    status = RawNotificationStatus.UNPARSED,
                    rawNotificationId = raw.id,
                    message = "Подготовлена подсказка: ${parseResult.amount.stripTrailingZeros().toPlainString()} ${parseResult.currency}"
                )
            }

            is ParseResult.Unparsed -> {
                rawNotificationDao.upsert(
                    raw.copy(
                        status = RawNotificationStatus.UNPARSED.name,
                        updatedAt = now
                    )
                )
                ProcessingOutcome(
                    status = RawNotificationStatus.UNPARSED,
                    rawNotificationId = raw.id,
                    message = "Не распознано — сохранено во Входящие"
                )
            }

            is ParseResult.Matched -> {
                val accounts = accountDao.getActive()
                val canonicalGroupId = KnownPackages.groupIdForPackage(raw.packageName)
                val account = accounts.firstOrNull { it.packageName.equals(raw.packageName, true) && it.isEnabled }
                    ?: accounts.firstOrNull { it.packageName.equals(raw.packageName, true) }
                    ?: canonicalGroupId?.let { gid -> accounts.firstOrNull { it.id == gid } }
                    ?: accounts.firstOrNull { it.id == DefaultIds.ACC_CASH_VND }
                    ?: accounts.first()

                val txTimestamp = parseResult.parsedTimestamp ?: raw.postTime

                // 3-minute semantic deduplication (same account + type + currency + exact amount)
                val semanticDup = transactionDao.findSemanticCandidates(
                    accountId = account.id,
                    type = parseResult.type.name,
                    currency = parseResult.currency,
                    startMs = txTimestamp - SEMANTIC_DEDUP_WINDOW_MS,
                    endMs = txTimestamp + SEMANTIC_DEDUP_WINDOW_MS
                ).firstOrNull { it.originalAmount.compareTo(parseResult.amount) == 0 }

                if (semanticDup != null) {
                    rawNotificationDao.upsert(
                        raw.copy(
                            status = RawNotificationStatus.DUPLICATE.name,
                            matchedRuleId = parseResult.ruleId,
                            transactionId = semanticDup.id,
                            suggestedType = null,
                            suggestedAmount = null,
                            suggestedCurrency = null,
                            updatedAt = now
                        )
                    )
                    return ProcessingOutcome(
                        status = RawNotificationStatus.DUPLICATE,
                        rawNotificationId = raw.id,
                        transactionId = semanticDup.id,
                        message = "Семантический дубликат пропущен"
                    )
                }

                val sourceType = runCatching { AccountSourceType.valueOf(account.sourceType) }
                    .getOrDefault(AccountSourceType.BANK)

                // Update accountNumber and SDC balance if provided
                if (account.trackBalance && parseResult.balanceAfter != null) {
                    val updatedAccount = account.copy(
                        accountNumber = account.accountNumber ?: parseResult.accountNumber,
                        currentBalance = parseResult.balanceAfter,
                        updatedAt = now
                    )
                    accountDao.upsert(updatedAccount)
                } else if (account.accountNumber == null && parseResult.accountNumber != null) {
                    accountDao.upsert(account.copy(accountNumber = parseResult.accountNumber, updatedAt = now))
                } else if (account.trackBalance && parseResult.currency.equals(account.defaultCurrency, ignoreCase = true)) {
                    val newBalance = when (parseResult.type) {
                        TransactionType.EXPENSE -> account.currentBalance.subtract(parseResult.amount)
                        TransactionType.INCOME -> account.currentBalance.add(parseResult.amount)
                        TransactionType.TRANSFER -> account.currentBalance
                    }
                    accountDao.updateBalance(account.id, newBalance, now)
                }

                // Capture USDT hub rate snapshot
                val snapshot = exchangeRateRepository.buildRateSnapshotFor(
                    currency = parseResult.currency,
                    tryFetchUnknownCrypto = allowNetworkRateLookup
                )

                // Auto-categorize
                val categoryRules = categoryRuleDao.getActiveEnabled()
                val categorySearchText = listOfNotNull(parseResult.note, raw.title, raw.text).joinToString(" ")
                val categoryId = categoryMatcher.matchCategoryId(
                    text = categorySearchText,
                    rules = categoryRules,
                    accountSourceType = sourceType,
                    transactionType = parseResult.type
                )

                val txId = UuidGenerator.newId(txTimestamp)
                val tx = TransactionEntity(
                    id = txId,
                    type = parseResult.type.name,
                    originalAmount = parseResult.amount,
                    originalCurrency = parseResult.currency,
                    rateToUsdt = snapshot.rateToUsdt,
                    usdtToUsd = snapshot.usdtToUsd,
                    usdtToRub = snapshot.usdtToRub,
                    usdtToVnd = snapshot.usdtToVnd,
                    accountId = account.id,
                    categoryId = categoryId,
                    merchant = extractMerchant(parseResult.note, account),
                    note = parseResult.note ?: raw.title.ifBlank { raw.text }.take(140),
                    timestamp = txTimestamp,
                    source = TransactionSource.NOTIFICATION.name,
                    rawNotificationId = raw.id,
                    createdAt = now,
                    updatedAt = now
                )

                // Save raw notification and transaction
                rawNotificationDao.upsert(
                    raw.copy(
                        status = RawNotificationStatus.PARSED.name,
                        matchedRuleId = parseResult.ruleId,
                        transactionId = txId,
                        suggestedType = null,
                        suggestedAmount = null,
                        suggestedCurrency = null,
                        updatedAt = now
                    )
                )

                // Detect potential P2P transfer pair
                val candidates = transactionDao.getUnlinkedCandidatesBetween(
                    startMs = tx.timestamp - P2P_WINDOW_MS,
                    endMs = tx.timestamp + P2P_WINDOW_MS
                )
                val match = p2pDetector.findBestMatch(
                    newTransaction = tx,
                    newAccount = account,
                    candidates = candidates,
                    accountsById = accounts.associateBy { it.id }
                )

                val finalTx = if (match != null) {
                    tx.copy(suggestedLinkTransactionId = match.id)
                } else {
                    tx
                }
                transactionDao.upsert(finalTx)
                if (match != null) {
                    transactionDao.updateSuggestedLink(match.id, txId, now)
                }

                ProcessingOutcome(
                    status = RawNotificationStatus.PARSED,
                    rawNotificationId = raw.id,
                    transactionId = txId,
                    matchedRuleName = parseResult.ruleName,
                    suggestedTransferLinkId = match?.id,
                    message = "Распознано: ${parseResult.amount.stripTrailingZeros().toPlainString()} ${parseResult.currency}"
                )
            }
        }
    }

    private fun extractMerchant(note: String?, account: AccountEntity): String {
        if (!note.isNullOrBlank()) {
            return note.trim().take(48)
        }
        return account.name
    }

    private fun computeHash(packageName: String, title: String, text: String): String {
        val raw = "$packageName|${title.trim()}|${text.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val DEDUP_WINDOW_MS = 60_000L
        private const val SEMANTIC_DEDUP_WINDOW_MS = 3 * 60_000L
        private const val P2P_WINDOW_MS = 20 * 60_000L
    }
}
