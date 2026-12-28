package com.kopilochka.app.service

import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.parser.KnownPackages
import com.kopilochka.app.domain.parser.ParseResult
import java.security.MessageDigest

internal object NotificationAccountResolver {
    fun resolve(accounts: List<AccountEntity>, packageName: String): AccountEntity? {
        val canonicalGroupId = KnownPackages.groupIdForPackage(packageName)
        return accounts.firstOrNull { it.packageName.equals(packageName, true) && it.isEnabled }
            ?: accounts.firstOrNull { it.packageName.equals(packageName, true) }
            ?: canonicalGroupId?.let { gid -> accounts.firstOrNull { it.id == gid } }
    }
}

internal object NotificationDeduplicator {
    fun computeHash(packageName: String, title: String, text: String): String {
        val raw = "$packageName|${title.trim()}|${text.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun findSemanticDuplicate(
        candidates: List<TransactionEntity>,
        account: AccountEntity,
        parseResult: ParseResult.Matched,
        noteText: String
    ): TransactionEntity? {
        val balanceChanged = parseResult.balanceAfter != null &&
            account.trackBalance &&
            account.currentBalance.compareTo(parseResult.balanceAfter) != 0
        if (balanceChanged) return null

        val incomingNote = noteText.trim()
        return candidates.firstOrNull { candidate ->
            if (candidate.originalAmount.compareTo(parseResult.amount) != 0) return@firstOrNull false
            val candNote = candidate.note?.trim().orEmpty()
            if (candNote.isNotEmpty() && incomingNote.isNotEmpty() &&
                !candNote.equals(incomingNote, ignoreCase = true)
            ) {
                return@firstOrNull false
            }
            true
        }
    }
}
