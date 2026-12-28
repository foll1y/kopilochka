package com.kopilochka.app.domain.parser

import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.domain.model.ParserRuleAction
import com.kopilochka.app.domain.model.ParserTransactionType
import com.kopilochka.app.domain.model.TransactionType
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

sealed class ParseResult {
    data class Ignored(val ruleId: String, val ruleName: String) : ParseResult()

    data class Matched(
        val ruleId: String,
        val ruleName: String,
        val type: TransactionType,
        val amount: BigDecimal,
        val currency: String,
        val balanceAfter: BigDecimal? = null,
        val accountNumber: String? = null,
        val note: String? = null,
        val parsedTimestamp: Long? = null
    ) : ParseResult()

    data class Suggested(
        val type: TransactionType,
        val amount: BigDecimal,
        val currency: String,
        val balanceAfter: BigDecimal? = null,
        val reason: String
    ) : ParseResult()

    data object Unparsed : ParseResult()
}

object AmountParser {
    private val whitespaceRegex = Regex("[\\s\\u00A0]+")

    fun parse(raw: String?, currencyHint: String? = null): BigDecimal? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(whitespaceRegex, "")
        if (cleaned.isEmpty()) return null

        val lastComma = cleaned.lastIndexOf(',')
        val lastDot = cleaned.lastIndexOf('.')

        val normalized = when {
            lastComma >= 0 && lastDot >= 0 -> {
                if (lastComma > lastDot) {
                    // European format: 1.250,50
                    cleaned.replace(".", "").replace(",", ".")
                } else {
                    // US / VN bank format: 1,250.50
                    cleaned.replace(",", "")
                }
            }
            lastComma >= 0 -> {
                val commas = cleaned.count { it == ',' }
                val digitsAfter = cleaned.length - lastComma - 1
                if (commas > 1 || digitsAfter == 3) {
                    // Thousands separators: 148,000 or 1,250,000
                    cleaned.replace(",", "")
                } else {
                    // Decimal comma: 100,50
                    cleaned.replace(",", ".")
                }
            }
            lastDot >= 0 -> {
                val dots = cleaned.count { it == '.' }
                val digitsAfter = cleaned.length - lastDot - 1
                val intPart = cleaned.substring(0, lastDot)
                when {
                    dots > 1 -> cleaned.replace(".", "") // 1.250.000
                    digitsAfter == 3 && currencyHint.equals("VND", ignoreCase = true) && intPart != "0" ->
                        cleaned.replace(".", "") // Vietnamese dot thousands: 148.000 VND
                    else -> cleaned
                }
            }
            else -> cleaned
        }

        return runCatching {
            val value = BigDecimal(normalized)
            if (value.compareTo(BigDecimal.ZERO) < 0) null else value
        }.getOrNull()
    }
}

class NotificationParserEngine {

    private val currencyStopwords = setOf(
        "VIA", "THE", "FOR", "AND", "HAS", "WAS", "FROM", "WITH", "QR", "PAY",
        "APP", "NEW", "NOW", "YOU", "YOUR", "INTO", "ONTO", "FEE", "AT", "IN",
        "ON", "TO", "OF", "IS", "BE", "OR", "BY", "AS", "AN", "IT", "NO", "OK",
        "MIN", "MAX", "TOP", "UP", "OUT", "ALL", "DAY", "PER", "SEC", "BUY",
        "SELL", "P2P", "OTC", "KYC", "VIP", "API", "SMS", "OTP", "PIN", "URL",
        "REWARD", "REWARDS", "POINT", "POINTS", "PTS", "BONUS", "BONUSES",
        "CASHBACK", "VOUCHER", "VOUCHERS", "COUPON", "COUPONS", "MILE", "MILES",
        "STAR", "STARS", "TICKET", "TICKETS", "SCORE", "LEVEL", "TIER", "PRIZE",
        "PRIZES", "GIFT", "GIFTS", "XP", "BALL", "BALLS", "DAYS", "HOUR", "HOURS",
        "HRS", "MINS", "SECS", "WEEK", "WEEKS", "MONTH", "MONTHS", "YEAR", "YEARS",
        "TIME", "TIMES", "ITEM", "ITEMS", "ORDER", "ORDERS", "CARD", "CARDS",
        "USER", "USERS", "STEP", "STEPS", "TASK", "TASKS", "PERCENT", "PCT",
        "ACCOUNT", "WALLET", "COINS", "TOKENS", "SHARES", "TRIES", "CHANCE",
        "CHANCES", "AUTO", "CLICK", "CHECK", "DETAILS", "SUCCESS", "REDEEMED",
        "CREDITED", "DEPOSITED", "PAID", "SPENT", "TOTAL", "MORE", "LESS", "FREE",
        "GET", "WIN", "EARN", "UPTO", "LEFT", "ONLY", "EACH", "EVERY", "PLUS", "OFF"
    )

    private val currencyCodeRegex = Regex("^[A-Z]{2,10}$")

    fun parse(
        packageName: String,
        title: String,
        text: String,
        rules: List<ParserRuleEntity>,
        zoneId: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh"),
        useHeuristicFallback: Boolean = true
    ): ParseResult {
        val combined = buildCombinedText(title, text)
        if (combined.isBlank()) return ParseResult.Unparsed

        val applicable = rules.filter {
            it.isEnabled &&
                it.deletedAt == null &&
                KnownPackages.matchesRulePackage(it.packageName, packageName)
        }

        val ignoreRules = applicable
            .filter { it.action == ParserRuleAction.IGNORE.name }
            .sortedBy { it.priority }

        for (rule in ignoreRules) {
            val regex = compileSafely(rule.regexPattern) ?: continue
            if (regex.containsMatchIn(combined)) {
                return ParseResult.Ignored(rule.id, rule.name)
            }
        }

        // Global gatekeeper: never create transactions from declined/failed, promo, or payment reminder notices
        if (useHeuristicFallback) {
            SmartFinancialHeuristicParser.checkNonTransactionGatekeeper(combined)?.let { return it }
        }

        val matchRules = applicable
            .filter { it.action == ParserRuleAction.MATCH.name }
            .sortedBy { it.priority }

        for (rule in matchRules) {
            val regex = compileSafely(rule.regexPattern) ?: continue
            for (match in regex.findAll(combined)) {
                val rawCurrency = groupOrNull(match, rule.currencyGroup) ?: rule.fixedCurrency ?: continue
                val currencyCandidate = SmartFinancialHeuristicParser.normalizeCurrency(rawCurrency) ?: continue
                if (!isValidCurrency(currencyCandidate)) continue

                val amountRaw = groupOrNull(match, rule.amountGroup)
                val amount = AmountParser.parse(amountRaw, currencyCandidate) ?: continue
                if (amount.compareTo(BigDecimal.ZERO) <= 0) continue

                val signRaw = groupOrNull(match, rule.signGroup)?.trim()
                val txType = resolveTransactionType(rule.transactionType, signRaw)

                val balanceAfter = AmountParser.parse(groupOrNull(match, rule.balanceGroup), currencyCandidate)
                val accountNumber = groupOrNull(match, rule.accountNumberGroup)?.trim()?.takeIf { it.isNotEmpty() }
                val note = groupOrNull(match, rule.noteGroup)?.trim()?.takeIf { it.isNotEmpty() }
                val parsedTs = parseTimestamp(
                    dateRaw = groupOrNull(match, rule.dateGroup),
                    dateFormat = rule.dateFormat,
                    zoneId = zoneId
                )

                return ParseResult.Matched(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    type = txType,
                    amount = amount,
                    currency = currencyCandidate,
                    balanceAfter = balanceAfter,
                    accountNumber = accountNumber,
                    note = note,
                    parsedTimestamp = parsedTs
                )
            }
        }

        // Level 2 fallback: offline bidirectional heuristic parser
        return if (useHeuristicFallback) {
            SmartFinancialHeuristicParser.analyze(title, text)
        } else {
            ParseResult.Unparsed
        }
    }

    fun isValidCurrency(code: String): Boolean {
        return currencyCodeRegex.matches(code) && code !in currencyStopwords
    }

    private fun buildCombinedText(title: String, text: String): String =
        buildCombinedNotificationText(title, text)

    private fun resolveTransactionType(ruleType: String, sign: String?): TransactionType {
        return when (ruleType) {
            ParserTransactionType.EXPENSE.name -> TransactionType.EXPENSE
            ParserTransactionType.INCOME.name -> TransactionType.INCOME
            ParserTransactionType.TRANSFER.name -> TransactionType.TRANSFER
            else -> when {
                sign == "-" || sign == "−" -> TransactionType.EXPENSE
                sign == "+" -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
        }
    }

    private fun groupOrNull(match: MatchResult, groupIndex: Int): String? {
        if (groupIndex <= 0 || groupIndex >= match.groupValues.size) return null
        return match.groupValues[groupIndex].takeIf { it.isNotEmpty() }
    }

    private fun parseTimestamp(dateRaw: String?, dateFormat: String?, zoneId: ZoneId): Long? {
        if (dateRaw.isNullOrBlank() || dateFormat.isNullOrBlank()) return null
        return runCatching {
            val formatter = DateTimeFormatter.ofPattern(dateFormat)
            val ldt = LocalDateTime.parse(dateRaw.trim(), formatter)
            ldt.atZone(zoneId).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun compileSafely(pattern: String): Regex? {
        regexCache[pattern]?.let { return it }
        val compiled = runCatching { Regex(pattern) }.getOrNull() ?: return null
        if (regexCache.size > 256) {
            regexCache.clear()
        }
        regexCache[pattern] = compiled
        return compiled
    }

    companion object {
        private val regexCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()
    }
}

internal fun buildCombinedNotificationText(title: String, text: String): String {
    val cleanTitle = title.trim()
    val cleanText = text.trim()
    return when {
        cleanTitle.isEmpty() -> cleanText
        cleanText.isEmpty() -> cleanTitle
        cleanText.startsWith(cleanTitle) -> cleanText
        else -> "$cleanTitle\n$cleanText"
    }
}
