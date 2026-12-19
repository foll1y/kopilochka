package com.kopilochka.app.domain.category

import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.domain.model.AccountSourceType
import com.kopilochka.app.domain.model.TransactionType

class CategoryAutoMatcher {
    fun matchCategoryId(
        text: String?,
        rules: List<CategoryRuleEntity>,
        accountSourceType: AccountSourceType,
        transactionType: TransactionType,
        defaultDepositCategoryId: String = DefaultIds.CAT_DEPOSIT,
        defaultUncategorizedId: String = DefaultIds.CAT_UNCATEGORIZED,
        defaultTransferCategoryId: String = DefaultIds.CAT_TRANSFER
    ): String {
        if (transactionType == TransactionType.TRANSFER) {
            return defaultTransferCategoryId
        }

        val haystack = text?.trim().orEmpty()
        if (haystack.isNotEmpty()) {
            val activeRules = rules
                .filter { it.isEnabled && it.deletedAt == null && it.pattern.isNotBlank() }
                .sortedBy { it.priority }

            for (rule in activeRules) {
                val matched = if (rule.isRegex) {
                    runCatching {
                        Regex(rule.pattern, RegexOption.IGNORE_CASE).containsMatchIn(haystack)
                    }.getOrDefault(false)
                } else {
                    haystack.contains(rule.pattern, ignoreCase = true)
                }
                if (matched) return rule.categoryId
            }
        }

        if (accountSourceType == AccountSourceType.EXCHANGE && transactionType == TransactionType.INCOME) {
            return defaultDepositCategoryId
        }

        return defaultUncategorizedId
    }
}
