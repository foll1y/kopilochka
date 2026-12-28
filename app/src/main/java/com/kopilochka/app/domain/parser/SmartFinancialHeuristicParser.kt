package com.kopilochka.app.domain.parser

import com.kopilochka.app.domain.model.TransactionType
import java.math.BigDecimal

enum class MoneyTokenRole {
    TRANSACTION,
    BALANCE,
    FEE
}

data class ExtractedMoneyToken(
    val amount: BigDecimal,
    val currency: String,
    val sign: Char?,
    val role: MoneyTokenRole,
    val startIndex: Int,
    val endIndex: Int
)

/**
 * Level 2 offline heuristic financial parser.
 * Activates only when no explicit regex rule matched or ignored a notification.
 */
object SmartFinancialHeuristicParser {

    private val promoNoiseRegex = Regex(
        """(?iu)(?:bonus|reward|up to|earn up to|cashback|airdrop|launchpool|campaign|referral|promo(?:tion)?|lucky draw|giveaway|бонус|наград[аы]|получи(?:те)?\s+до|акци[яи]|выиграй|кэшбэк\s+до|розыгрыш|prizepool|voucher|ваучер)"""
    )
    private val securityNoiseRegex = Regex(
        """(?iu)(?:verification code|\botp\b|\b2fa\b|new device|logged in|login attempt|password changed|reset password|код подтверждения|вход в аккаунт|новое устройство|смена пароля)"""
    )
    private val chatNoiseRegex = Regex(
        """(?iu)(?:unread message|new message|replied to|непрочитан[а-яА-ЯёЁ]*\s+сообщени|новое сообщение|вам написал)"""
    )
    private val nonFinalStatusRegex = Regex(
        """(?iu)(?:\bfailed\b|\bdeclined\b|\brejected\b|\bcancell?ed\b|\bunsuccessful\b|\bexpired\b|\bpending\b|\bsubmitted\b|\bprocessing\b|awaiting confirmation|in progress|insufficient\s+(?:funds|balance)|ошибк[аи]|отклонен[оа]?|отменен[оа]?|не удалось|недостаточно средств|в обработке|заявка создана|ожидает подтверждения|в ожидании|thất bại|không thành công|bị từ chối|đã hủy)"""
    )
    private val reminderNoiseRegex = Regex(
        """(?iu)(?:\breminder\b|payment\s+due|bill\s+due|due\s+(?:date|on|soon|tomorrow|today)|upcoming\s+(?:payment|bill)|scheduled\s+payment|auto[\s-]?pay\s+(?:reminder|upcoming)|напоминани[ея]|срок\s+оплаты|к\s+оплате|предстоящ[а-яА-ЯёЁ]*\s+плат[её]ж|не\s+забудьте\s+оплатить|nhắc\s+(?:thanh\s+toán|nợ|hẹn)|đến\s+hạn\s+thanh\s+toán|sắp\s+đến\s+hạn)"""
    )

    private val completedCashbackRegex = Regex(
        """(?iu)(?:(?:cashback|reward\s+points?|кэшбэк|кешбэк)[\s\S]{0,160}?(?:redeemed\s+into|is\s+successfully\s+redeemed|credited|received|зачислен[а-яА-ЯёЁ]*|начислен[а-яА-ЯёЁ]*|получен[а-яА-ЯёЁ]*)|(?:redeemed\s+into|credited|received|зачислен[а-яА-ЯёЁ]*|начислен[а-яА-ЯёЁ]*|получен[а-яА-ЯёЁ]*)[\s\S]{0,80}?(?:cashback|кэшбэк|кешбэк))"""
    )

    private val incomeKeywordRegex = Regex(
        """(?iu)(?:deposit(?:ed)?|received|credited|redeemed\s+into|cashback\s+(?:is\s+successfully\s+)?redeemed|top[\s-]?up|refund(?:ed)?|cash[\s-]?in|incoming|пополнен[а-яА-ЯёЁ]*|депозит[а-яА-ЯёЁ]*|зачислен[а-яА-ЯёЁ]*|начислен[а-яА-ЯёЁ]*|получен[а-яА-ЯёЁ]*|поступ(?:ил[а-яА-ЯёЁ]*|лени[а-яА-ЯёЁ]*)|возврат[а-яА-ЯёЁ]*|входящ[а-яА-ЯёЁ]+|nhận được|nạp tiền|cộng|\+\s*\d)"""
    )
    private val expenseKeywordRegex = Regex(
        """(?iu)(?:withdraw(?:al|n)?|paid|payment|spent|purchase(?:d)?|debited|charged|sent|checkout|vietqr|card payment|вывод[а-яА-ЯёЁ]*|выведен[а-яА-ЯёЁ]*|оплат[а-яА-ЯёЁ]*|оплатил[а-яА-ЯёЁ]*|списан[а-яА-ЯёЁ]*|сняти[ея]|покупк[а-яА-ЯёЁ]*|отправлен[а-яА-ЯёЁ]*|перевел[а-яА-ЯёЁ]*|расход[а-яА-ЯёЁ]*|thanh toán|rút tiền|trừ tiền|giao dịch thành công\s*-\s*)"""
    )

    // Mask non-monetary numeric noise before scanning
    private val dateMaskRegex = Regex("""\b\d{1,4}[/.-]\d{1,2}[/.-]\d{1,4}\b""")
    private val timeMaskRegex = Regex("""\b\d{1,2}:\d{2}(?::\d{2})?\b""")
    private val idMaskRegex = Regex("""(?iu)(?:TK:\S+|(?:#|ID[:\s]?|Order[:\s]?|Ref[:\s]?|TxID[:\s]?|ND:\s*\d{6,})\s*[A-Z0-9-]{4,})""")
    private val pctMaskRegex = Regex("""[+-]?\d+(?:[.,]\d+)?%""")

    private const val CURRENCY_PATTERN =
        """VND|VNĐ|₫|đ|dong|донг[а-яА-ЯёЁ]*|US\$|USD|\$|RUB|₽|руб\.?|USDT|USDC|BTC|ETH|SOL|TON|BNB|TRX|XRP|DOGE|LTC|SUI|NOT|PEPE|ARB|OP|POL|MATIC|AVAX|ADA|DOT|LINK|SHIB|XLM|UNI|FDUSD|DAI|ATOM|NEAR|APT|WLD|HMSTR|CATI|DOGS|BCH|ETC|FIL|HBAR|ICP|AAVE|MKR|INJ|SEI|TIA|STRK|ENA|ONDO|BGB|OKB|KCS|LBK"""

    // Suffix form: "-148.000 VND", "250.5 USDT", "12 500 ₽"
    private val suffixAmountRegex = Regex(
        """(?iu)([+-−]?)\s*(\d[\d\s\u00A0,.]*\d|\d)\s*($CURRENCY_PATTERN)(?![A-Za-zА-Яа-яЁё])"""
    )

    // Prefix form: "$15.50", "₫ 118,000", "-₽500"
    private val prefixAmountRegex = Regex(
        """(?iu)([+-−]?)\s*(US\$|\$|₫|₽)\s*(\d[\d\s\u00A0,.]*\d|\d)(?!\d)"""
    )

    private val balanceContextRegex = Regex(
        """(?iu)(?:\bsdc\b|số dư|so du|\bsd:|\bbalance\b|\bavail(?:able)?\b|остаток|доступно|баланс|remaining)"""
    )
    private val feeContextRegex = Regex(
        """(?iu)(?:\bfee\b|комисс[а-яА-ЯёЁ]*|\bphí\b|\bnetwork fee\b|\bgas\b)"""
    )

    fun checkNonTransactionGatekeeper(combined: String): ParseResult.Ignored? {
        if (chatNoiseRegex.containsMatchIn(combined)) {
            return ParseResult.Ignored("heuristic_chat", "Умный фильтр: сообщение чата")
        }
        if (securityNoiseRegex.containsMatchIn(combined)) {
            return ParseResult.Ignored("heuristic_security", "Умный фильтр: код/вход")
        }
        if (reminderNoiseRegex.containsMatchIn(combined)) {
            return ParseResult.Ignored("heuristic_reminder", "Умный фильтр: напоминание о платеже")
        }
        val isCompletedCashback = completedCashbackRegex.containsMatchIn(combined)
        if (!isCompletedCashback && promoNoiseRegex.containsMatchIn(combined)) {
            return ParseResult.Ignored("heuristic_promo", "Умный фильтр: промо/бонус")
        }
        if (nonFinalStatusRegex.containsMatchIn(combined)) {
            return ParseResult.Ignored("heuristic_status", "Умный фильтр: промежуточный или отменённый статус")
        }
        return null
    }

    fun analyze(title: String, text: String): ParseResult {
        val combined = buildCombined(title, text)
        if (combined.isBlank()) return ParseResult.Unparsed

        // 1. Gatekeeper rejects promos, security/OTP, chat noise, reminders, and failed/pending notices
        checkNonTransactionGatekeeper(combined)?.let { return it }

        // 2. Extract monetary tokens bidirectionally
        val tokens = extractTokens(combined)
        if (tokens.isEmpty()) return ParseResult.Unparsed

        val txTokens = tokens.filter { it.role == MoneyTokenRole.TRANSACTION }
        val balanceToken = tokens.firstOrNull { it.role == MoneyTokenRole.BALANCE }
        val primary = txTokens.firstOrNull() ?: return ParseResult.Unparsed

        // 3. Infer transaction direction
        val hasIncomeCue = incomeKeywordRegex.containsMatchIn(combined)
        val hasExpenseCue = expenseKeywordRegex.containsMatchIn(combined)
        val signDirection = when (primary.sign) {
            '+' -> TransactionType.INCOME
            '-', '−' -> TransactionType.EXPENSE
            else -> null
        }

        val resolvedType: TransactionType? = when {
            signDirection != null -> signDirection
            hasIncomeCue && !hasExpenseCue -> TransactionType.INCOME
            hasExpenseCue && !hasIncomeCue -> TransactionType.EXPENSE
            else -> null
        }

        // 4. Confidence check
        return if (txTokens.size == 1 && resolvedType != null) {
            ParseResult.Matched(
                ruleId = "heuristic_auto",
                ruleName = "Умный парсер",
                type = resolvedType,
                amount = primary.amount,
                currency = primary.currency,
                balanceAfter = balanceToken?.amount,
                note = combined.lineSequence().firstOrNull { it.isNotBlank() }?.take(100)
            )
        } else {
            val fallbackType = resolvedType ?: if (hasIncomeCue) TransactionType.INCOME else TransactionType.EXPENSE
            val reason = when {
                resolvedType == null -> "Неоднозначное направление (доход/расход)"
                else -> "Найдено несколько сумм (${txTokens.size})"
            }
            ParseResult.Suggested(
                type = fallbackType,
                amount = primary.amount,
                currency = primary.currency,
                balanceAfter = balanceToken?.amount,
                reason = reason
            )
        }
    }

    fun extractTokens(text: String): List<ExtractedMoneyToken> {
        val masked = maskNoise(text)
        val found = mutableListOf<ExtractedMoneyToken>()

        suffixAmountRegex.findAll(masked).forEach { match ->
            val signChar = match.groupValues[1].trim().firstOrNull()
            val rawNum = match.groupValues[2]
            val rawCur = match.groupValues[3]
            val currency = normalizeCurrency(rawCur) ?: return@forEach
            val amount = AmountParser.parse(rawNum, currency) ?: return@forEach
            if (amount <= BigDecimal.ZERO) return@forEach
            val role = classifyRole(text, match.range.first)
            found += ExtractedMoneyToken(
                amount = amount,
                currency = currency,
                sign = signChar,
                role = role,
                startIndex = match.range.first,
                endIndex = match.range.last + 1
            )
        }

        prefixAmountRegex.findAll(masked).forEach { match ->
            val overlaps = found.any { existing ->
                match.range.first < existing.endIndex && (match.range.last + 1) > existing.startIndex
            }
            if (overlaps) return@forEach
            val signChar = match.groupValues[1].trim().firstOrNull()
            val rawCur = match.groupValues[2]
            val rawNum = match.groupValues[3]
            val currency = normalizeCurrency(rawCur) ?: return@forEach
            val amount = AmountParser.parse(rawNum, currency) ?: return@forEach
            if (amount <= BigDecimal.ZERO) return@forEach
            val role = classifyRole(text, match.range.first)
            found += ExtractedMoneyToken(
                amount = amount,
                currency = currency,
                sign = signChar,
                role = role,
                startIndex = match.range.first,
                endIndex = match.range.last + 1
            )
        }

        return found.sortedBy { it.startIndex }
    }

    fun normalizeCurrency(raw: String): String? {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase()
        return when {
            lower == "vnd" || lower == "vnđ" || lower == "₫" || lower == "đ" || lower == "dong" || lower.startsWith("донг") -> "VND"
            lower == "usd" || lower == "$" || lower == "us$" -> "USD"
            lower == "rub" || lower == "₽" || lower.startsWith("руб") -> "RUB"
            else -> trimmed.uppercase().takeIf { it.length in 2..10 && it.all { ch -> ch in 'A'..'Z' } }
        }
    }

    private fun classifyRole(originalText: String, startIndex: Int): MoneyTokenRole {
        val prefixStart = (startIndex - 28).coerceAtLeast(0)
        val prefix = originalText.substring(prefixStart, startIndex)
        // Prefer the cue closest to the amount
        val balanceMatch = balanceContextRegex.findAll(prefix).lastOrNull()
        val feeMatch = feeContextRegex.findAll(prefix).lastOrNull()
        return when {
            balanceMatch != null && (feeMatch == null || balanceMatch.range.first > feeMatch.range.first) ->
                MoneyTokenRole.BALANCE
            feeMatch != null ->
                MoneyTokenRole.FEE
            else ->
                MoneyTokenRole.TRANSACTION
        }
    }

    private fun maskNoise(input: String): String {
        fun maskWithSpaces(s: String, regex: Regex): String =
            regex.replace(s) { m -> " ".repeat(m.value.length) }

        var out = input
        out = maskWithSpaces(out, dateMaskRegex)
        out = maskWithSpaces(out, timeMaskRegex)
        out = maskWithSpaces(out, idMaskRegex)
        out = maskWithSpaces(out, pctMaskRegex)
        return out
    }

    fun isSecuritySensitive(title: String, text: String): Boolean {
        val combined = buildCombinedNotificationText(title, text)
        return combined.isNotBlank() && securityNoiseRegex.containsMatchIn(combined)
    }

    private fun buildCombined(title: String, text: String): String =
        buildCombinedNotificationText(title, text)
}
