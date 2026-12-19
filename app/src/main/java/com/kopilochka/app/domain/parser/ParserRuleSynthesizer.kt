package com.kopilochka.app.domain.parser

import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.domain.model.ParserRuleAction
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import java.math.BigDecimal

/**
 * Level 3 self-learning rule generator:
 * builds a regex rule from a push text the user confirmed manually and self-verifies
 * that NotificationParserEngine matches the original notification with exact values.
 */
object ParserRuleSynthesizer {

    private val anchorStopwords = setOf(
        "the", "and", "for", "you", "your", "has", "been", "was", "with", "from", "via",
        "into", "onto", "that", "this", "have", "are", "not", "but", "will", "can",
        "ваш", "ваша", "вашу", "вашем", "было", "была", "для", "или", "при", "под", "что",
        "на", "по", "от", "до", "за", "из", "успешно", "пожалуйста", "нажмите",
        "của", "bạn", "đã", "cho", "với", "từ"
    )

    private val wordRegex = Regex("""[A-Za-zА-Яа-яЁёÀ-ỹ]{3,}""")

    fun synthesize(
        packageName: String,
        appLabel: String,
        title: String,
        text: String,
        type: TransactionType,
        amount: BigDecimal,
        currency: String,
        now: Long = System.currentTimeMillis()
    ): ParserRuleEntity? {
        val combined = buildCombined(title, text)
        if (combined.isBlank() || amount <= BigDecimal.ZERO) return null

        val targetCurrency = currency.uppercase()
        val tokens = SmartFinancialHeuristicParser.extractTokens(combined)
        val matchedToken = tokens.firstOrNull {
            it.amount.compareTo(amount) == 0 && it.currency.equals(targetCurrency, ignoreCase = true)
        } ?: return null

        val beforeSlice = combined.substring(0, matchedToken.startIndex)
        val afterSlice = combined.substring(matchedToken.endIndex)

        val rawSegment = combined.substring(matchedToken.startIndex, matchedToken.endIndex)
        val isPrefixCurrency = rawSegment.trimStart().firstOrNull()?.let { it == '$' || it == '₫' || it == '₽' } == true

        val anchorBefore = wordRegex.findAll(beforeSlice)
            .map { it.value }
            .filter { it.lowercase() !in anchorStopwords }
            .lastOrNull()

        val anchorAfter = wordRegex.findAll(afterSlice)
            .map { it.value }
            .filter { it.lowercase() !in anchorStopwords }
            .firstOrNull()

        if (anchorBefore == null && anchorAfter == null) return null

        val amountCapture = """([\d\s\u00A0,.]+)"""
        val curCapture = """(VND|VNĐ|₫|dong|US\$|RUB|₽|руб\.?|[A-Z]{2,10}|\$)(?![A-Za-zА-Яа-яЁё])"""

        val corePattern = if (isPrefixCurrency) {
            // Group 1 = currency, Group 2 = amount
            """$curCapture\s*$amountCapture"""
        } else {
            // Group 1 = amount, Group 2 = currency
            """$amountCapture\s*$curCapture"""
        }

        val regexPattern = buildString {
            append("(?iu)")
            if (anchorBefore != null) {
                append(Regex.escape(anchorBefore))
                append("""[\s\S]{0,60}?""")
            }
            append(corePattern)
            if (anchorAfter != null && anchorBefore == null) {
                append("""[\s\S]{0,40}?""")
                append(Regex.escape(anchorAfter))
            }
        }

        val rule = ParserRuleEntity(
            id = UuidGenerator.newId(now),
            name = "${appLabel.ifBlank { packageName.substringAfterLast('.') }} — авто (${anchorBefore ?: anchorAfter})",
            packageName = packageName,
            action = ParserRuleAction.MATCH.name,
            transactionType = type.name,
            regexPattern = regexPattern,
            amountGroup = if (isPrefixCurrency) 2 else 1,
            currencyGroup = if (isPrefixCurrency) 1 else 2,
            fixedCurrency = targetCurrency.takeIf { isPrefixCurrency && rawSegment.contains(Regex("""[\$₫₽]""")) },
            priority = 15,
            isEnabled = true,
            isBuiltIn = false,
            createdAt = now,
            updatedAt = now
        )

        // Self-verify against original notification
        val engine = NotificationParserEngine()
        val verify = engine.parse(
            packageName = packageName,
            title = title,
            text = text,
            rules = listOf(rule),
            useHeuristicFallback = false
        )
        return if (verify is ParseResult.Matched &&
            verify.ruleId == rule.id &&
            verify.type == type &&
            verify.amount.compareTo(amount) == 0 &&
            verify.currency.equals(targetCurrency, ignoreCase = true)
        ) {
            rule
        } else {
            null
        }
    }

    private fun buildCombined(title: String, text: String): String {
        val cleanTitle = title.trim()
        val cleanText = text.trim()
        return when {
            cleanTitle.isEmpty() -> cleanText
            cleanText.isEmpty() -> cleanTitle
            cleanText.startsWith(cleanTitle) -> cleanText
            else -> "$cleanTitle\n$cleanText"
        }
    }
}
