package com.kopilochka.app.domain.transfer

import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.currency.RateSnapshot
import com.kopilochka.app.domain.model.AccountSourceType
import com.kopilochka.app.domain.model.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

class P2pTransferDetector(
    private val windowMs: Long = 20 * 60 * 1000L, // ±20 minutes
    private val toleranceRatio: BigDecimal = BigDecimal("0.05") // ±5%
) {
    fun findBestMatch(
        newTransaction: TransactionEntity,
        newAccount: AccountEntity,
        candidates: List<TransactionEntity>,
        accountsById: Map<String, AccountEntity>
    ): TransactionEntity? {
        if (newTransaction.type == TransactionType.TRANSFER.name) return null
        if (newTransaction.linkedTransactionId != null) return null

        val newSource = runCatching { AccountSourceType.valueOf(newAccount.sourceType) }.getOrNull()
            ?: return null
        if (newSource == AccountSourceType.CASH) return null

        val newUsdt = toUsdt(newTransaction)
        if (newUsdt <= BigDecimal.ZERO) return null

        val ranked = candidates
            .asSequence()
            .filter { candidate ->
                candidate.id != newTransaction.id &&
                    candidate.deletedAt == null &&
                    candidate.linkedTransactionId == null &&
                    candidate.suggestedLinkTransactionId == null &&
                    candidate.type != TransactionType.TRANSFER.name &&
                    abs(candidate.timestamp - newTransaction.timestamp) <= windowMs
            }
            .mapNotNull { candidate ->
                val candidateAccount = accountsById[candidate.accountId] ?: return@mapNotNull null
                val candidateSource = runCatching {
                    AccountSourceType.valueOf(candidateAccount.sourceType)
                }.getOrNull() ?: return@mapNotNull null

                val isBankExchangePair =
                    (newSource == AccountSourceType.EXCHANGE && candidateSource == AccountSourceType.BANK) ||
                        (newSource == AccountSourceType.BANK && candidateSource == AccountSourceType.EXCHANGE)
                if (!isBankExchangePair) return@mapNotNull null

                val isOppositeDirection =
                    (newTransaction.type == TransactionType.EXPENSE.name && candidate.type == TransactionType.INCOME.name) ||
                        (newTransaction.type == TransactionType.INCOME.name && candidate.type == TransactionType.EXPENSE.name)
                if (!isOppositeDirection) return@mapNotNull null

                val candUsdt = toUsdt(candidate)
                if (candUsdt <= BigDecimal.ZERO) return@mapNotNull null

                val maxVal = if (newUsdt >= candUsdt) newUsdt else candUsdt
                val diffRatio = newUsdt.subtract(candUsdt).abs()
                    .divide(maxVal, 6, RoundingMode.HALF_UP)

                if (diffRatio <= toleranceRatio) {
                    val timeDiff = abs(candidate.timestamp - newTransaction.timestamp)
                    Triple(candidate, diffRatio, timeDiff)
                } else {
                    null
                }
            }
            .sortedWith(compareBy<Triple<TransactionEntity, BigDecimal, Long>> { it.second }.thenBy { it.third })
            .toList()

        if (ranked.isEmpty()) return null
        if (ranked.size >= 2) {
            val first = ranked[0]
            val second = ranked[1]
            val ratioGap = second.second.subtract(first.second).abs()
            val timeGap = abs(second.third - first.third)
            if (ratioGap <= AMBIGUOUS_RATIO_GAP && timeGap <= AMBIGUOUS_TIME_GAP_MS) {
                return null
            }
        }
        return ranked.first().first
    }

    companion object {
        private val AMBIGUOUS_RATIO_GAP = BigDecimal("0.005")
        private const val AMBIGUOUS_TIME_GAP_MS = 2 * 60_000L
    }

    private fun toUsdt(tx: TransactionEntity): BigDecimal {
        return CurrencyConverter.convert(
            amount = tx.originalAmount,
            currency = tx.originalCurrency,
            snapshot = RateSnapshot(
                rateToUsdt = tx.rateToUsdt,
                usdtToUsd = tx.usdtToUsd,
                usdtToRub = tx.usdtToRub,
                usdtToVnd = tx.usdtToVnd
            )
        ).usdt
    }
}
