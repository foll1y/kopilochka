package com.kopilochka.app.domain.merchant

data class CleanedMerchantResult(
    val merchant: String,
    val counterpartyAccount: String?,
    val allAccountCandidates: List<String>,
    val cleanKeyword: String?
)

object MerchantCleaner {

    private val genericTitles = setOf(
        "уведомление пользовательского приложения",
        "notification",
        "уведомление",
        "custom app notification"
    )

    private val dottedBankRefRegex =
        Regex("""(?i)\b(?:MBVCB|IBFT|NAPAS|VIETQR|VCB|TCB|ACB|BIDV|MB)(?:\.\d+)+\.?""")

    private val prefixedIdRegex =
        Regex("""(?i)\b(?:FT|REF|ID|TXN|ORD|MA|MAGD|TRACE)[-:#.]?\d{4,}\b""")

    private val bankFieldHeaderRegex =
        Regex("""(?i)(?:VietinBank:\d{2}/\d{2}/\d{4}\s+\d{2}:\d{2}|TK:\S+|SDC:[\d,.]+\s*[A-Z]{2,5}|GD:[+-]?[\d,.]+\s*[A-Z]{2,5}|ND:)""")

    private val ownLineHeaderRegex =
        Regex("""(?im)^(?:TK|SDC|GD|VietinBank)\s*:[^\r\n]*$""")

    private val explicitCounterpartyRegex =
        Regex("""(?i)(?:CT\s*DEN|CT\s*DI|TK\s*(?:NHAN|CHUYEN|DOI\s*UNG)?|STK|ACC(?:OUNT)?|TO\s*ACC|FROM\s*ACC)[:\s#-]*(\d{6,20})\b""")

    private val standaloneDigitsRegex =
        Regex("""(?<![A-Za-z0-9])(\d{6,20})(?![A-Za-z0-9])""")

    private val compactDateDigitsRegex =
        Regex("""^202\d[01]\d[0-3]\d$""")

    private val alphaNumCodeRegex =
        Regex("""(?i)\b(?=[A-Z0-9]*[A-Z])(?=[A-Z0-9]*\d)[A-Z0-9]{8,}\b""")

    private val dateRegex =
        Regex("""\b(?:\d{4}[/.-]\d{1,2}[/.-]\d{1,2}|\d{1,2}[/.-]\d{1,2}(?:[/.-]\d{2,4})?)\b""")

    private val timeRegex =
        Regex("""\b\d{1,2}:\d{2}(?::\d{2})?\b""")

    private val maskedCardRegex =
        Regex("""(?i)(?:\*{2,}|x{3,})\d{3,4}\b""")

    private val residualAmountRegex =
        Regex("""(?i)[+-]?\s*\d[\d,.]*\s*(?:VND|VNĐ|₫|USD|USDT|RUB|₽)\b""")

    private val serviceWordsRegex =
        Regex(
            """(?i)\b(?:CHUYEN\s+TIEN\s+DEN|CHUYEN\s+TIEN\s+TU|CHUYEN\s+TIEN|CHUYEN\s+KHOAN|CT\s+DEN|CT\s+DI|CASH\s+IN|CASH\s+OUT|CASHIN|CASHOUT|TOP\s+UP|TOPUP|MA\s+GD|MAGD|NAPAS247|NAPAS|IBFT|MBVCB|CITAD|QRPAY|TRACE|TXN|REF|STK|TK|ND)\b"""
        )

    private val trailingShortCodeRegex =
        Regex("""\s+\d{3,5}$""")

    private val separatorRegex =
        Regex("""[:;|/_•·]+|\s+-\s+""")

    private val whitespaceRegex =
        Regex("""\s+""")

    private val letterRegex =
        Regex("""[A-Za-zА-Яа-яЁёÀ-ỹ]""")

    private val keepUpperWords = setOf("FPT", "KFC", "ATM", "VIP", "Q1", "Q2", "Q7", "P2P", "QR", "SMS")

    private val brandReplacements: List<Pair<Regex, String>> = listOf(
        "highlands coffee" to "Highlands Coffee",
        "bach hoa xanh" to "Bach Hoa Xanh",
        "phuc long" to "Phuc Long",
        "circle k" to "Circle K",
        "xanh sm" to "Xanh SM",
        "grabfood" to "GrabFood",
        "shopeepay" to "ShopeePay",
        "zalopay" to "ZaloPay",
        "winmart" to "WinMart",
        "coopmart" to "Co.opmart",
        "vinaphone" to "VinaPhone",
        "mobifone" to "Mobifone",
        "highlands" to "Highlands",
        "starbucks" to "Starbucks",
        "viettel" to "Viettel",
        "vietqr" to "VietQR",
        "shopee" to "Shopee",
        "lazada" to "Lazada",
        "lotte" to "Lotte",
        "aeon" to "AEON",
        "momo" to "MoMo",
        "grab" to "Grab",
        "tiki" to "Tiki",
        "fpt" to "FPT"
    ).map { (raw, replacement) ->
        Regex("""(?i)\b${Regex.escape(raw)}\b""") to replacement
    }

    fun analyze(
        rawNote: String?,
        rawTitle: String?,
        rawText: String?,
        ownAccountNumber: String?,
        fallbackAccountName: String
    ): CleanedMerchantResult {
        val candidates = extractAccountCandidates(
            rawNote = rawNote,
            rawText = rawText,
            ownAccountNumber = ownAccountNumber
        )
        val counterpartyAccount = candidates.firstOrNull()

        val sourceForName = when {
            !rawNote.isNullOrBlank() -> rawNote.trim()
            !rawTitle.isNullOrBlank() && isMeaningfulTitle(rawTitle, fallbackAccountName) -> rawTitle.trim()
            !rawText.isNullOrBlank() -> rawText.trim()
            else -> ""
        }

        val cleaned = cleanMerchantText(sourceForName)
        val hasEnoughLetters = cleaned != null && letterRegex.findAll(cleaned).count() >= 2
        val cleanKeyword = if (hasEnoughLetters) cleaned else null
        val merchant = cleanKeyword ?: fallbackAccountName.ifBlank { "Операция" }

        return CleanedMerchantResult(
            merchant = merchant,
            counterpartyAccount = counterpartyAccount,
            allAccountCandidates = candidates,
            cleanKeyword = cleanKeyword
        )
    }

    fun extractCounterpartyAccount(
        note: String?,
        merchant: String?,
        ownAccountNumber: String? = null
    ): String? {
        val combinedNote = note?.trim().takeUnless { it.isNullOrEmpty() }
        val fromNote = extractAccountCandidates(
            rawNote = combinedNote,
            rawText = merchant,
            ownAccountNumber = ownAccountNumber
        ).firstOrNull()
        return fromNote
    }

    fun normalizeAccountNumber(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.filter { it.isDigit() }
        return digits.takeIf { it.length >= 4 }
    }

    private val genericPaymentKeywords = setOf(
        "vietqr", "qr", "qrpay", "qr pay", "bybit pay", "bybit card", "binance pay",
        "payment", "transfer", "card", "deposit", "withdraw", "withdrawal",
        "оплата", "перевод", "пополнение", "вывод", "покупка", "списание", "платеж", "платёж",
        "thanh toan", "chuyen tien", "chuyen khoan"
    )

    fun suggestMatchKeyword(
        merchant: String?,
        note: String?,
        accountName: String?
    ): String? {
        val accLower = accountName?.trim()?.lowercase().orEmpty()
        val fromNote = cleanMerchantText(note)
        if (fromNote != null &&
            letterRegex.findAll(fromNote).count() >= 2 &&
            fromNote.lowercase() != accLower &&
            fromNote.lowercase() !in genericPaymentKeywords
        ) {
            return fromNote
        }

        val fromMerchant = cleanMerchantText(merchant) ?: merchant?.trim()?.takeIf { it.isNotEmpty() }
        if (fromMerchant != null &&
            letterRegex.findAll(fromMerchant).count() >= 2 &&
            fromMerchant.lowercase() != accLower &&
            fromMerchant.lowercase() !in genericPaymentKeywords
        ) {
            return truncateByWord(fromMerchant, 36)
        }
        return null
    }

    private fun extractAccountCandidates(
        rawNote: String?,
        rawText: String?,
        ownAccountNumber: String?
    ): List<String> {
        val normalizedOwn = normalizeAccountNumber(ownAccountNumber)
        val source = if (!rawNote.isNullOrBlank()) {
            rawNote
        } else {
            rawText.orEmpty().replace(ownLineHeaderRegex, " ")
        }
        if (source.isBlank()) return emptyList()

        val scrubbed = source
            .replace(dottedBankRefRegex, " ")
            .replace(prefixedIdRegex, " ")
            .replace(Regex("""(?i)\bTK:\S+"""), " ")
            .replace(Regex("""(?i)\bSDC:[\d,.]+\s*[A-Z]{2,5}"""), " ")
            .replace(Regex("""(?i)\bGD:[+-]?[\d,.]+\s*[A-Z]{2,5}"""), " ")

        val explicit = explicitCounterpartyRegex.findAll(scrubbed)
            .map { it.groupValues[1] }
            .filter { it != normalizedOwn }
            .toList()

        val standalone = standaloneDigitsRegex.findAll(scrubbed)
            .map { it.groupValues[1] }
            .filter { it != normalizedOwn }
            .toList()

        val combined = (explicit + standalone).distinct()
        if (combined.size <= 1) return combined

        val nonDate = combined.filterNot { compactDateDigitsRegex.matches(it) }
        return if (nonDate.isNotEmpty()) nonDate else combined
    }

    private fun isMeaningfulTitle(title: String, fallbackAccountName: String): Boolean {
        val lower = title.trim().lowercase()
        if (lower.isEmpty()) return false
        if (lower in genericTitles) return false
        if (fallbackAccountName.isNotBlank() && lower == fallbackAccountName.trim().lowercase()) return false
        return true
    }

    private fun cleanMerchantText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var working = raw.trim()

        working = working
            .replace(bankFieldHeaderRegex, " ")
            .replace(dottedBankRefRegex, " ")
            .replace(prefixedIdRegex, " ")
            .replace(alphaNumCodeRegex, " ")
            .replace(dateRegex, " ")
            .replace(timeRegex, " ")
            .replace(maskedCardRegex, " ")
            .replace(residualAmountRegex, " ")
            .replace(Regex("""\b\d{6,}\b"""), " ")
            .replace(serviceWordsRegex, " ")
            .replace(separatorRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim(' ', '-', '.', ',', ':', ';', '!', '?', '"', '\'', '(', ')', '[', ']')

        // Drop trailing short numeric reference codes (e.g. "MoMo 2009") when preceded by letters
        while (letterRegex.containsMatchIn(working) && trailingShortCodeRegex.containsMatchIn(working)) {
            working = working.replace(trailingShortCodeRegex, "").trim()
        }

        if (working.isEmpty()) return null
        if (letterRegex.findAll(working).count() < 2) return null

        val cased = working.split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word -> normalizeWordCase(word) }

        var branded = cased
        for ((regex, replacement) in brandReplacements) {
            branded = branded.replace(regex, replacement)
        }

        return truncateByWord(branded.replace(whitespaceRegex, " ").trim(), 36)
    }

    private fun normalizeWordCase(word: String): String {
        val upper = word.uppercase()
        if (upper in keepUpperWords) return upper
        val letters = word.filter { it.isLetter() }
        if (letters.length >= 3 && letters.all { it.isUpperCase() }) {
            return word.lowercase().replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase() else ch.toString()
            }
        }
        return word
    }

    private fun truncateByWord(value: String, maxLen: Int): String {
        if (value.length <= maxLen) return value
        val cut = value.take(maxLen)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace >= maxLen / 2) {
            cut.substring(0, lastSpace).trimEnd(' ', '-', '.', ',')
        } else {
            cut.trimEnd(' ', '-', '.', ',')
        }
    }
}
