package com.kopilochka.app.domain.rules

import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.TransactionType
import java.math.BigDecimal
import java.util.concurrent.ConcurrentHashMap

data class TransactionRuleInput(
    val rawText: String,
    val merchant: String?,
    val note: String?,
    val counterpartyAccount: String?,
    val accountCandidates: List<String> = emptyList(),
    val sourceAccountId: String,
    val type: TransactionType,
    val amount: BigDecimal,
    val currency: String
)

data class RuleEvaluationResult(
    val ignoredByRuleId: String? = null,
    val ignoredByRuleName: String? = null,
    val merchant: String? = null,
    val categoryId: String? = null,
    val type: TransactionType? = null,
    val matchedCounterpartyId: String? = null,
    val matchedRuleId: String? = null
)

data class RetroactiveMatch(
    val transaction: TransactionEntity,
    val newMerchant: String?,
    val newCategoryId: String?,
    val newType: TransactionType?,
    val willDelete: Boolean = false
)

object TransactionRuleEngine {

    private val regexCache = ConcurrentHashMap<String, Regex>()

    fun matchesRule(rule: TransactionRuleEntity, input: TransactionRuleInput): Boolean {
        val textPattern = rule.textContains?.trim()?.takeIf { it.isNotEmpty() }
        val ruleAccount = MerchantCleaner.normalizeAccountNumber(rule.counterpartyAccount)
        val sourceAccId = rule.sourceAccountId?.trim()?.takeIf { it.isNotEmpty() }
        val matchType = rule.matchType?.trim()?.takeIf { it.isNotEmpty() }
        val currency = rule.currency?.trim()?.takeIf { it.isNotEmpty() }
        val minAmount = rule.minAmount
        val maxAmount = rule.maxAmount

        val hasAnyCondition = textPattern != null ||
            ruleAccount != null ||
            sourceAccId != null ||
            matchType != null ||
            currency != null ||
            minAmount != null ||
            maxAmount != null
        if (!hasAnyCondition) return false

        if (sourceAccId != null && input.sourceAccountId != sourceAccId) return false
        if (matchType != null && !input.type.name.equals(matchType, ignoreCase = true)) return false
        if (currency != null && !input.currency.equals(currency, ignoreCase = true)) return false
        if (minAmount != null && input.amount < minAmount) return false
        if (maxAmount != null && input.amount > maxAmount) return false
        if (ruleAccount != null && !matchesAccountNumber(ruleAccount, input)) return false

        if (textPattern != null) {
            val haystack = buildHaystack(input)
            val matched = if (rule.useRegex) {
                val regex = compileSafely(textPattern) ?: return false
                regex.containsMatchIn(haystack)
            } else {
                haystack.contains(textPattern, ignoreCase = true)
            }
            if (!matched) return false
        }

        return true
    }

    fun matchesCounterparty(cp: CounterpartyEntity, input: TransactionRuleInput): Boolean {
        val accNum = MerchantCleaner.normalizeAccountNumber(cp.accountNumber)
        if (accNum != null && matchesAccountNumber(accNum, input)) {
            return true
        }
        val keyword = cp.matchKeyword?.trim()?.takeIf { it.isNotEmpty() }
        if (keyword != null) {
            val haystack = buildHaystack(input)
            if (haystack.contains(keyword, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    fun evaluate(
        input: TransactionRuleInput,
        rules: List<TransactionRuleEntity>,
        counterparties: List<CounterpartyEntity>
    ): RuleEvaluationResult {
        val activeRules = rules
            .filter { it.isEnabled && it.deletedAt == null }
            .sortedBy { it.priority }

        for (rule in activeRules) {
            if (rule.actionIgnore && matchesRule(rule, input)) {
                return RuleEvaluationResult(
                    ignoredByRuleId = rule.id,
                    ignoredByRuleName = rule.name
                )
            }
        }

        val activeCps = counterparties.filter { it.deletedAt == null }
        val bestByAccount = activeCps.firstOrNull { cp ->
            val accNum = MerchantCleaner.normalizeAccountNumber(cp.accountNumber)
            accNum != null && matchesAccountNumber(accNum, input)
        }
        val bestCounterparty = bestByAccount ?: activeCps
            .filter { cp ->
                val kw = cp.matchKeyword?.trim().orEmpty()
                kw.isNotEmpty() && buildHaystack(input).contains(kw, ignoreCase = true)
            }
            .maxByOrNull { it.matchKeyword?.trim()?.length ?: 0 }

        var outMerchant: String? = bestCounterparty?.displayName?.trim()?.takeIf { it.isNotEmpty() }
        var outCategoryId: String? = bestCounterparty?.defaultCategoryId?.takeIf { it.isNotBlank() }
        var outType: TransactionType? = bestCounterparty?.defaultType?.let { parseTypeOrNull(it) }

        val matchedRule = activeRules.firstOrNull { !it.actionIgnore && matchesRule(it, input) }
        if (matchedRule != null) {
            matchedRule.setMerchant?.trim()?.takeIf { it.isNotEmpty() }?.let { outMerchant = it }
            matchedRule.setCategoryId?.takeIf { it.isNotBlank() }?.let { outCategoryId = it }
            matchedRule.setType?.let { parseTypeOrNull(it) }?.let { outType = it }
        }

        return RuleEvaluationResult(
            merchant = outMerchant,
            categoryId = outCategoryId,
            type = outType,
            matchedCounterpartyId = bestCounterparty?.id,
            matchedRuleId = matchedRule?.id
        )
    }

    fun findRetroactiveMatchesForRule(
        rule: TransactionRuleEntity,
        transactions: List<TransactionEntity>,
        excludeTxId: String? = null
    ): List<RetroactiveMatch> {
        val results = mutableListOf<RetroactiveMatch>()
        for (tx in transactions) {
            if (tx.deletedAt != null || tx.id == excludeTxId) continue
            val input = buildInputFromTransaction(tx)
            if (!matchesRule(rule, input)) continue

            if (rule.actionIgnore) {
                results += RetroactiveMatch(
                    transaction = tx,
                    newMerchant = null,
                    newCategoryId = null,
                    newType = null,
                    willDelete = true
                )
            } else {
                val targetMerchant = rule.setMerchant?.trim()?.takeIf { it.isNotEmpty() && it != tx.merchant }
                val targetCategoryId = rule.setCategoryId?.takeIf { it.isNotBlank() && it != tx.categoryId }
                val targetType = rule.setType?.let { parseTypeOrNull(it) }?.takeIf { it.name != tx.type }
                if (targetMerchant != null || targetCategoryId != null || targetType != null) {
                    results += RetroactiveMatch(
                        transaction = tx,
                        newMerchant = targetMerchant,
                        newCategoryId = targetCategoryId,
                        newType = targetType,
                        willDelete = false
                    )
                }
            }
        }
        return results
    }

    fun findRetroactiveMatchesForCounterparty(
        cp: CounterpartyEntity,
        transactions: List<TransactionEntity>,
        excludeTxId: String? = null
    ): List<RetroactiveMatch> {
        val hasAccount = MerchantCleaner.normalizeAccountNumber(cp.accountNumber) != null
        val hasKeyword = !cp.matchKeyword.isNullOrBlank()
        if (!hasAccount && !hasKeyword) return emptyList()

        val results = mutableListOf<RetroactiveMatch>()
        for (tx in transactions) {
            if (tx.deletedAt != null || tx.id == excludeTxId) continue
            val input = buildInputFromTransaction(tx)
            if (!matchesCounterparty(cp, input)) continue

            val targetMerchant = cp.displayName.trim().takeIf { it.isNotEmpty() && it != tx.merchant }
            val targetCategoryId = cp.defaultCategoryId?.takeIf { it.isNotBlank() && it != tx.categoryId }
            val targetType = cp.defaultType?.let { parseTypeOrNull(it) }?.takeIf { it.name != tx.type }
            if (targetMerchant != null || targetCategoryId != null || targetType != null) {
                results += RetroactiveMatch(
                    transaction = tx,
                    newMerchant = targetMerchant,
                    newCategoryId = targetCategoryId,
                    newType = targetType,
                    willDelete = false
                )
            }
        }
        return results
    }

    fun generateRuleName(
        rule: TransactionRuleEntity,
        accountsById: Map<String, AccountEntity>,
        categoriesById: Map<String, CategoryEntity>
    ): String {
        val conditionPart = buildList {
            rule.textContains?.trim()?.takeIf { it.isNotEmpty() }?.let {
                add(if (rule.useRegex) "/${it.take(18)}/" else "«${it.take(20)}»")
            }
            MerchantCleaner.normalizeAccountNumber(rule.counterpartyAccount)?.let {
                add("Счёт …${it.takeLast(4)}")
            }
            rule.sourceAccountId?.let { accountsById[it]?.name }?.let { add(it) }
            rule.matchType?.let {
                add(
                    when (it) {
                        TransactionType.EXPENSE.name -> "Траты"
                        TransactionType.INCOME.name -> "Доходы"
                        TransactionType.TRANSFER.name -> "Переводы"
                        else -> it
                    }
                )
            }
            if (rule.minAmount != null || rule.maxAmount != null) {
                val cur = rule.currency?.takeIf { it.isNotBlank() }.orEmpty()
                val range = when {
                    rule.minAmount != null && rule.maxAmount != null ->
                        "${rule.minAmount.stripTrailingZeros().toPlainString()}–${rule.maxAmount.stripTrailingZeros().toPlainString()}"
                    rule.minAmount != null -> "≥ ${rule.minAmount.stripTrailingZeros().toPlainString()}"
                    else -> "≤ ${rule.maxAmount!!.stripTrailingZeros().toPlainString()}"
                }
                add("$range $cur".trim())
            } else if (!rule.currency.isNullOrBlank()) {
                add(rule.currency.uppercase())
            }
        }.joinToString(" · ").ifBlank { "Правило" }

        val actionPart = if (rule.actionIgnore) {
            "Игнор"
        } else {
            buildList {
                rule.setMerchant?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it.take(18)) }
                rule.setCategoryId?.let { categoriesById[it]?.name?.substringBefore(" /") }?.let { add(it) }
                rule.setType?.let {
                    add(
                        when (it) {
                            TransactionType.EXPENSE.name -> "Расход"
                            TransactionType.INCOME.name -> "Доход"
                            TransactionType.TRANSFER.name -> "Перевод"
                            else -> it
                        }
                    )
                }
            }.joinToString(", ").ifBlank { "Без изменений" }
        }

        return "$conditionPart → $actionPart"
    }

    private fun buildInputFromTransaction(tx: TransactionEntity): TransactionRuleInput {
        val detectedAccount = tx.counterpartyAccount
            ?: MerchantCleaner.extractCounterpartyAccount(tx.note, tx.merchant)
        val type = parseTypeOrNull(tx.type) ?: TransactionType.EXPENSE
        return TransactionRuleInput(
            rawText = listOfNotNull(tx.merchant, tx.note).joinToString(" "),
            merchant = tx.merchant,
            note = tx.note,
            counterpartyAccount = detectedAccount,
            accountCandidates = listOfNotNull(detectedAccount),
            sourceAccountId = tx.accountId,
            type = type,
            amount = tx.originalAmount,
            currency = tx.originalCurrency
        )
    }

    private fun matchesAccountNumber(targetDigits: String, input: TransactionRuleInput): Boolean {
        val inputNorm = MerchantCleaner.normalizeAccountNumber(input.counterpartyAccount)
        if (inputNorm != null && inputNorm == targetDigits) return true
        if (input.accountCandidates.any { MerchantCleaner.normalizeAccountNumber(it) == targetDigits }) return true
        if (input.rawText.contains(targetDigits)) return true
        return false
    }

    private fun buildHaystack(input: TransactionRuleInput): String {
        return listOfNotNull(input.merchant, input.note, input.rawText).joinToString(" ")
    }

    private fun parseTypeOrNull(raw: String): TransactionType? =
        runCatching { TransactionType.valueOf(raw.uppercase()) }.getOrNull()

    private fun compileSafely(pattern: String): Regex? {
        regexCache[pattern]?.let { return it }
        val compiled = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull() ?: return null
        if (regexCache.size > 256) {
            regexCache.clear()
        }
        regexCache[pattern] = compiled
        return compiled
    }
}
