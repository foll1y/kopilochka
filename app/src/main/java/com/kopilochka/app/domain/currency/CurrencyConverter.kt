package com.kopilochka.app.domain.currency

import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.RateCalculationMode
import java.math.BigDecimal
import java.math.RoundingMode

data class RateSnapshot(
    val rateToUsdt: BigDecimal, // 1 unit of originalCurrency = rateToUsdt USDT
    val usdtToUsd: BigDecimal,
    val usdtToRub: BigDecimal,
    val usdtToVnd: BigDecimal
)

data class ConvertedAmounts(
    val usdt: BigDecimal,
    val usd: BigDecimal,
    val rub: BigDecimal,
    val vnd: BigDecimal
) {
    fun get(currency: DisplayCurrency): BigDecimal = when (currency) {
        DisplayCurrency.USD -> usd
        DisplayCurrency.RUB -> rub
        DisplayCurrency.VND -> vnd
    }
}

object CurrencyConverter {
    private const val RATE_SCALE = 12
    private const val CALC_SCALE = 12

    fun convert(
        amount: BigDecimal,
        currency: String,
        snapshot: RateSnapshot
    ): ConvertedAmounts {
        val upper = currency.uppercase()
        val usdtAmount = when (upper) {
            "USDT" -> amount
            "VND" -> divideSafe(amount, snapshot.usdtToVnd)
            "RUB" -> divideSafe(amount, snapshot.usdtToRub)
            "USD" -> divideSafe(amount, snapshot.usdtToUsd)
            else -> amount.multiply(snapshot.rateToUsdt)
        }

        val usd = if (upper == "USD") amount else usdtAmount.multiply(snapshot.usdtToUsd)
        val rub = if (upper == "RUB") amount else usdtAmount.multiply(snapshot.usdtToRub)
        val vnd = if (upper == "VND") amount else usdtAmount.multiply(snapshot.usdtToVnd)

        return ConvertedAmounts(
            usdt = usdtAmount,
            usd = usd,
            rub = rub,
            vnd = vnd
        )
    }

    fun convertTransaction(
        transaction: TransactionEntity,
        mode: RateCalculationMode,
        currentRates: Map<String, ExchangeRateEntity>
    ): ConvertedAmounts {
        return when (mode) {
            RateCalculationMode.AT_TRANSACTION_TIME -> convert(
                amount = transaction.originalAmount,
                currency = transaction.originalCurrency,
                snapshot = RateSnapshot(
                    rateToUsdt = transaction.rateToUsdt,
                    usdtToUsd = transaction.usdtToUsd,
                    usdtToRub = transaction.usdtToRub,
                    usdtToVnd = transaction.usdtToVnd
                )
            )
            RateCalculationMode.CURRENT -> {
                val snapshot = snapshotFromMap(
                    currency = transaction.originalCurrency,
                    currentRates = currentRates,
                    fallbackSnapshot = RateSnapshot(
                        rateToUsdt = transaction.rateToUsdt,
                        usdtToUsd = transaction.usdtToUsd,
                        usdtToRub = transaction.usdtToRub,
                        usdtToVnd = transaction.usdtToVnd
                    )
                )
                convert(transaction.originalAmount, transaction.originalCurrency, snapshot)
            }
        }
    }

    fun hasMissingRate(
        transaction: TransactionEntity,
        mode: RateCalculationMode,
        currentRates: Map<String, ExchangeRateEntity>
    ): Boolean {
        val upper = transaction.originalCurrency.uppercase()
        if (upper in setOf("USDT", "USD", "RUB", "VND")) return false
        return when (mode) {
            RateCalculationMode.AT_TRANSACTION_TIME -> transaction.rateToUsdt <= BigDecimal.ZERO
            RateCalculationMode.CURRENT -> {
                val current = currentRates[upper]?.usdtPerUnit?.takeIf { it > BigDecimal.ZERO }
                current == null && transaction.rateToUsdt <= BigDecimal.ZERO
            }
        }
    }

    fun snapshotFromMap(
        currency: String,
        currentRates: Map<String, ExchangeRateEntity>,
        fallbackSnapshot: RateSnapshot = RateSnapshot(
            rateToUsdt = BigDecimal.ZERO,
            usdtToUsd = BigDecimal.ONE,
            usdtToRub = BigDecimal("83.5"),
            usdtToVnd = BigDecimal("26300")
        )
    ): RateSnapshot {
        val upper = currency.uppercase()
        val usdtToUsd = currentRates["USD"]?.unitsPerUsdt?.takeIf { it > BigDecimal.ZERO }
            ?: fallbackSnapshot.usdtToUsd
        val usdtToRub = currentRates["RUB"]?.unitsPerUsdt?.takeIf { it > BigDecimal.ZERO }
            ?: fallbackSnapshot.usdtToRub
        val usdtToVnd = currentRates["VND"]?.unitsPerUsdt?.takeIf { it > BigDecimal.ZERO }
            ?: fallbackSnapshot.usdtToVnd

        val rateToUsdt = when (upper) {
            "USDT" -> BigDecimal.ONE
            "USD" -> divideSafe(BigDecimal.ONE, usdtToUsd)
            "RUB" -> divideSafe(BigDecimal.ONE, usdtToRub)
            "VND" -> divideSafe(BigDecimal.ONE, usdtToVnd)
            else -> currentRates[upper]?.usdtPerUnit?.takeIf { it > BigDecimal.ZERO }
                ?: fallbackSnapshot.rateToUsdt
        }

        return RateSnapshot(
            rateToUsdt = rateToUsdt.setScale(RATE_SCALE, RoundingMode.HALF_UP),
            usdtToUsd = usdtToUsd,
            usdtToRub = usdtToRub,
            usdtToVnd = usdtToVnd
        )
    }

    fun formatAmount(amount: BigDecimal, currency: String): String {
        val upper = currency.uppercase()
        return when (upper) {
            "VND" -> "${formatGrouped(amount, 0)} ₫"
            "RUB" -> "${formatGrouped(amount, 2)} ₽"
            "USD" -> {
                val sign = if (amount.signum() < 0) "-" else ""
                "$sign$${formatGrouped(amount.abs(), 2)}"
            }
            "USDT" -> "${formatCrypto(amount)} USDT"
            "USDC" -> "${formatCrypto(amount)} USDC"
            else -> "${formatCrypto(amount)} $upper"
        }
    }

    fun formatDisplayCurrency(amount: BigDecimal, currency: DisplayCurrency): String =
        formatAmount(amount, currency.code)

    fun formatGrouped(amount: BigDecimal, decimals: Int): String {
        val abs = amount.abs()
        val sign = if (amount.signum() < 0) "-" else ""
        val scaled = abs.setScale(decimals, RoundingMode.HALF_UP).toPlainString()
        val parts = scaled.split('.')
        val intPart = parts[0].reversed().chunked(3).joinToString(" ").reversed()
        return if (decimals > 0 && parts.size > 1) {
            val frac = parts[1].trimEnd('0')
            if (frac.isEmpty()) "$sign$intPart" else "$sign$intPart.$frac"
        } else {
            "$sign$intPart"
        }
    }

    fun formatCrypto(amount: BigDecimal): String {
        val abs = amount.abs()
        val sign = if (amount.signum() < 0) "-" else ""
        val scale = if (abs >= BigDecimal("100")) 2 else 6
        val plain = abs.setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        val parts = plain.split('.')
        val intPart = parts[0].reversed().chunked(3).joinToString(" ").reversed()
        return if (parts.size > 1) "$sign$intPart.${parts[1]}" else "$sign$intPart"
    }

    private fun divideSafe(numerator: BigDecimal, denominator: BigDecimal): BigDecimal {
        if (denominator.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO
        return numerator.divide(denominator, CALC_SCALE, RoundingMode.HALF_UP)
    }
}
