package com.kopilochka.app.service

import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.SeedEnsure
import com.kopilochka.app.data.local.TransactionRunner
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.CounterpartyDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import com.kopilochka.app.data.local.dao.TransactionRuleDao
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.repository.ExchangeRateRepository
import com.kopilochka.app.domain.category.CategoryAutoMatcher
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.AccountSourceType
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionSource
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import com.kopilochka.app.domain.parser.KnownPackages
import com.kopilochka.app.domain.parser.NotificationParserEngine
import com.kopilochka.app.domain.parser.ParseResult
import com.kopilochka.app.domain.parser.SmartFinancialHeuristicParser
import com.kopilochka.app.domain.rules.TransactionRuleEngine
import com.kopilochka.app.domain.rules.TransactionRuleInput
import com.kopilochka.app.domain.transfer.P2pTransferDetector
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val seedEnsure: SeedEnsure,
    private val transactionRunner: TransactionRunner,
    private val accountDao: AccountDao,
    private val categoryRuleDao: CategoryRuleDao,
    private val parserRuleDao: ParserRuleDao,
    private val rawNotificationDao: RawNotificationDao,
    private val transactionDao: TransactionDao,
    private val counterpartyDao: CounterpartyDao,
    private val transactionRuleDao: TransactionRuleDao,
    private val exchangeRateRepository: ExchangeRateRepository
) {
    private val parserEngine = NotificationParserEngine()
    private val categoryMatcher = CategoryAutoMatcher()
    private val p2pDetector = P2pTransferDetector()
    private val processMutex = Mutex()

    suspend fun process(
        packageName: String,
        appLabel: String,
        title: String,
        text: String,
        postTime: Long = System.currentTimeMillis(),
        allowNetworkRateLookup: Boolean = true,
        dedupWindowMs: Long = DEDUP_WINDOW_MS
    ): ProcessingOutcome = processMutex.withLock {
        seedEnsure.ensureSeeded()
        val now = System.currentTimeMillis()
        val contentHash = computeHash(packageName, title, text)
        val rawId = UuidGenerator.newId(now)

        // 1. Exact hash deduplication (24h for InboxStyle grouped lines, 60s default)
        val duplicate = rawNotificationDao.findRecentDuplicate(
            hash = contentHash,
            sinceTime = postTime - dedupWindowMs
        )
        if (duplicate != null) {
            if (dedupWindowMs > DEDUP_WINDOW_MS) {
                return@withLock ProcessingOutcome(
                    status = RawNotificationStatus.DUPLICATE,
                    rawNotificationId = duplicate.id,
                    transactionId = duplicate.transactionId,
                    message = "Дубликат пропущен"
                )
            }
            transactionRunner.runInTransaction {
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
                        transactionId = duplicate.transactionId,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }
            return@withLock ProcessingOutcome(
                status = RawNotificationStatus.DUPLICATE,
                rawNotificationId = rawId,
                transactionId = duplicate.transactionId,
                message = "Дубликат пропущен"
            )
        }

        // 2. Run parser rules (+ Level 2 heuristic fallback) outside DB transaction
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

        applyParseResult(
            raw = rawBase,
            parseResult = parseResult,
            now = now,
            allowNetworkRateLookup = allowNetworkRateLookup,
            isReparse = false
        )
    }

    suspend fun reparseUnparsedNotifications(allowNetworkRateLookup: Boolean = false): ReparseSummary =
        processMutex.withLock {
            seedEnsure.ensureSeeded()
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
                    allowNetworkRateLookup = allowNetworkRateLookup,
                    isReparse = true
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

            ReparseSummary(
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
        allowNetworkRateLookup: Boolean,
        isReparse: Boolean
    ): ProcessingOutcome {
        return when (parseResult) {
            is ParseResult.Ignored -> {
                val isSecurity = parseResult.ruleId == "heuristic_security" ||
                    SmartFinancialHeuristicParser.isSecuritySensitive(raw.title, raw.text)
                val sanitized = if (isSecurity) {
                    raw.copy(
                        title = if (SmartFinancialHeuristicParser.isSecuritySensitive(raw.title, "")) {
                            "Код безопасности"
                        } else {
                            raw.title
                        },
                        text = MASKED_SECURITY_TEXT,
                        status = RawNotificationStatus.IGNORED.name,
                        matchedRuleId = parseResult.ruleId,
                        suggestedType = null,
                        suggestedAmount = null,
                        suggestedCurrency = null,
                        updatedAt = now
                    )
                } else {
                    raw.copy(
                        status = RawNotificationStatus.IGNORED.name,
                        matchedRuleId = parseResult.ruleId,
                        suggestedType = null,
                        suggestedAmount = null,
                        suggestedCurrency = null,
                        updatedAt = now
                    )
                }
                transactionRunner.runInTransaction {
                    rawNotificationDao.upsert(sanitized)
                }
                ProcessingOutcome(
                    status = RawNotificationStatus.IGNORED,
                    rawNotificationId = raw.id,
                    matchedRuleName = parseResult.ruleName,
                    message = "Игнорировано: ${parseResult.ruleName}"
                )
            }

            is ParseResult.Suggested -> {
                transactionRunner.runInTransaction {
                    rawNotificationDao.upsert(
                        raw.copy(
                            status = RawNotificationStatus.UNPARSED.name,
                            suggestedType = parseResult.type.name,
                            suggestedAmount = parseResult.amount,
                            suggestedCurrency = parseResult.currency,
                            updatedAt = now
                        )
                    )
                }
                ProcessingOutcome(
                    status = RawNotificationStatus.UNPARSED,
                    rawNotificationId = raw.id,
                    message = "Подготовлена подсказка: ${parseResult.amount.stripTrailingZeros().toPlainString()} ${parseResult.currency}"
                )
            }

            is ParseResult.Unparsed -> {
                transactionRunner.runInTransaction {
                    rawNotificationDao.upsert(
                        raw.copy(
                            status = RawNotificationStatus.UNPARSED.name,
                            updatedAt = now
                        )
                    )
                }
                ProcessingOutcome(
                    status = RawNotificationStatus.UNPARSED,
                    rawNotificationId = raw.id,
                    message = "Не распознано — сохранено во Входящие"
                )
            }

            is ParseResult.Matched -> {
                // Capture USDT hub rate snapshot OUTSIDE DB transaction (may hit network)
                val snapshot = exchangeRateRepository.buildRateSnapshotFor(
                    currency = parseResult.currency,
                    tryFetchUnknownCrypto = allowNetworkRateLookup
                )

                var accountsPrecheck = accountDao.getActive()
                if (accountsPrecheck.isEmpty()) {
                    seedEnsure.ensureSeeded(force = true)
                    accountsPrecheck = accountDao.getActive()
                }
                if (accountsPrecheck.isEmpty()) {
                    transactionRunner.runInTransaction {
                        rawNotificationDao.upsert(
                            raw.copy(
                                status = RawNotificationStatus.UNPARSED.name,
                                updatedAt = now
                            )
                        )
                    }
                    return ProcessingOutcome(
                        status = RawNotificationStatus.UNPARSED,
                        rawNotificationId = raw.id,
                        message = "Нет активных счетов — сохранено во Входящие"
                    )
                }

                transactionRunner.runInTransaction {
                    val accounts = accountDao.getActive()
                    val canonicalGroupId = KnownPackages.groupIdForPackage(raw.packageName)
                    val account = accounts.firstOrNull { it.packageName.equals(raw.packageName, true) && it.isEnabled }
                        ?: accounts.firstOrNull { it.packageName.equals(raw.packageName, true) }
                        ?: canonicalGroupId?.let { gid -> accounts.firstOrNull { it.id == gid } }
                        ?: accounts.firstOrNull { it.id == DefaultIds.ACC_CASH_VND }
                        ?: accounts.firstOrNull()

                    if (account == null) {
                        rawNotificationDao.upsert(
                            raw.copy(
                                status = RawNotificationStatus.UNPARSED.name,
                                updatedAt = now
                            )
                        )
                        return@runInTransaction ProcessingOutcome(
                            status = RawNotificationStatus.UNPARSED,
                            rawNotificationId = raw.id,
                            message = "Нет активных счетов — сохранено во Входящие"
                        )
                    }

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
                        return@runInTransaction ProcessingOutcome(
                            status = RawNotificationStatus.DUPLICATE,
                            rawNotificationId = raw.id,
                            transactionId = semanticDup.id,
                            message = "Семантический дубликат пропущен"
                        )
                    }

                    val sourceType = runCatching { AccountSourceType.valueOf(account.sourceType) }
                        .getOrDefault(AccountSourceType.BANK)

                    val noteText = parseResult.note ?: raw.title.ifBlank { raw.text }.take(140)
                    val cleaned = MerchantCleaner.analyze(
                        rawNote = parseResult.note,
                        rawTitle = raw.title,
                        rawText = raw.text,
                        ownAccountNumber = parseResult.accountNumber ?: account.accountNumber,
                        fallbackAccountName = account.name
                    )
                    val counterparties = counterpartyDao.getActive()
                    val txRules = transactionRuleDao.getActiveEnabled()
                    val ruleInput = TransactionRuleInput(
                        rawText = listOfNotNull(raw.title, raw.text).joinToString(" "),
                        merchant = cleaned.merchant,
                        note = noteText,
                        counterpartyAccount = cleaned.counterpartyAccount,
                        accountCandidates = cleaned.allAccountCandidates,
                        sourceAccountId = account.id,
                        type = parseResult.type,
                        amount = parseResult.amount,
                        currency = parseResult.currency
                    )
                    val ruleEval = TransactionRuleEngine.evaluate(
                        input = ruleInput,
                        rules = txRules,
                        counterparties = counterparties
                    )

                    if (ruleEval.ignoredByRuleId != null) {
                        rawNotificationDao.upsert(
                            raw.copy(
                                status = RawNotificationStatus.IGNORED.name,
                                matchedRuleId = ruleEval.ignoredByRuleId,
                                suggestedType = null,
                                suggestedAmount = null,
                                suggestedCurrency = null,
                                updatedAt = now
                            )
                        )
                        return@runInTransaction ProcessingOutcome(
                            status = RawNotificationStatus.IGNORED,
                            rawNotificationId = raw.id,
                            matchedRuleName = ruleEval.ignoredByRuleName,
                            message = "Игнорировано: ${ruleEval.ignoredByRuleName ?: "правило операций"}"
                        )
                    }

                    val finalType = ruleEval.type ?: parseResult.type
                    val finalMerchant = ruleEval.merchant ?: cleaned.merchant

                    val latestAccountTxTs = transactionDao.getLatestTimestampForAccount(account.id)
                    val isNewestForAccount = latestAccountTxTs == null || txTimestamp >= latestAccountTxTs

                    // Update accountNumber and balance safely (never roll back on older/reparsed pushes)
                    if (account.trackBalance && parseResult.balanceAfter != null) {
                        val canOverwriteBalance = isNewestForAccount && (!isReparse || txTimestamp >= account.updatedAt)
                        if (canOverwriteBalance) {
                            accountDao.upsert(
                                account.copy(
                                    accountNumber = account.accountNumber ?: parseResult.accountNumber,
                                    currentBalance = parseResult.balanceAfter,
                                    updatedAt = now
                                )
                            )
                        } else if (account.accountNumber == null && parseResult.accountNumber != null) {
                            accountDao.upsert(account.copy(accountNumber = parseResult.accountNumber, updatedAt = now))
                        }
                    } else if (account.accountNumber == null && parseResult.accountNumber != null) {
                        accountDao.upsert(account.copy(accountNumber = parseResult.accountNumber, updatedAt = now))
                    } else if (account.trackBalance &&
                        parseResult.currency.equals(account.defaultCurrency, ignoreCase = true) &&
                        !isReparse
                    ) {
                        val newBalance = when (finalType) {
                            TransactionType.EXPENSE -> account.currentBalance.subtract(parseResult.amount)
                            TransactionType.INCOME -> account.currentBalance.add(parseResult.amount)
                            TransactionType.TRANSFER -> account.currentBalance
                        }
                        accountDao.updateBalance(account.id, newBalance, now)
                    }

                    // Auto-categorize (counterparty/rule override takes precedence over keyword matcher)
                    val categoryRules = categoryRuleDao.getActiveEnabled()
                    val categorySearchText = listOfNotNull(parseResult.note, raw.title, raw.text).joinToString(" ")
                    val categoryId = ruleEval.categoryId ?: if (finalType == TransactionType.TRANSFER) {
                        DefaultIds.CAT_TRANSFER
                    } else {
                        categoryMatcher.matchCategoryId(
                            text = categorySearchText,
                            rules = categoryRules,
                            accountSourceType = sourceType,
                            transactionType = finalType
                        )
                    }

                    val txId = UuidGenerator.newId(txTimestamp)
                    val tx = TransactionEntity(
                        id = txId,
                        type = finalType.name,
                        originalAmount = parseResult.amount,
                        originalCurrency = parseResult.currency,
                        rateToUsdt = snapshot.rateToUsdt,
                        usdtToUsd = snapshot.usdtToUsd,
                        usdtToRub = snapshot.usdtToRub,
                        usdtToVnd = snapshot.usdtToVnd,
                        accountId = account.id,
                        categoryId = categoryId,
                        merchant = finalMerchant,
                        note = noteText,
                        timestamp = txTimestamp,
                        source = TransactionSource.NOTIFICATION.name,
                        rawNotificationId = raw.id,
                        counterpartyAccount = cleaned.counterpartyAccount,
                        createdAt = now,
                        updatedAt = now
                    )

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
    }

    private fun computeHash(packageName: String, title: String, text: String): String {
        val raw = "$packageName|${title.trim()}|${text.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DEDUP_WINDOW_MS = 60_000L
        const val INBOX_STYLE_DEDUP_WINDOW_MS = 24 * 60 * 60_000L
        const val MASKED_SECURITY_TEXT = "[Скрыто: уведомление безопасности / OTP]"
        private const val SEMANTIC_DEDUP_WINDOW_MS = 3 * 60_000L
        private const val P2P_WINDOW_MS = 20 * 60_000L
    }
}
