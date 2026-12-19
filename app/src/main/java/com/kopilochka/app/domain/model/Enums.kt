package com.kopilochka.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class TransactionType {
    EXPENSE,
    INCOME,
    TRANSFER
}

@Serializable
enum class TransactionSource {
    NOTIFICATION,
    MANUAL
}

@Serializable
enum class AccountSourceType {
    BANK,
    EXCHANGE,
    CASH
}

@Serializable
enum class CategoryType {
    EXPENSE,
    INCOME,
    ANY,
    TRANSFER
}

@Serializable
enum class RawNotificationStatus {
    PARSED,
    UNPARSED,
    IGNORED,
    DUPLICATE,
    MANUALLY_HANDLED
}

@Serializable
enum class ParserRuleAction {
    MATCH,
    IGNORE
}

@Serializable
enum class ParserTransactionType {
    EXPENSE,
    INCOME,
    TRANSFER,
    AUTO
}

@Serializable
enum class DisplayCurrency(val code: String, val symbol: String, val labelRu: String) {
    USD("USD", "$", "USD"),
    RUB("RUB", "₽", "RUB"),
    VND("VND", "₫", "VND")
}

@Serializable
enum class RateCalculationMode {
    AT_TRANSACTION_TIME,
    CURRENT
}

@Serializable
enum class FiatRateSource {
    P2P,
    MARKET,
    MANUAL
}

@Serializable
enum class UsdtUsdMode {
    FIXED_ONE,
    MARKET
}

@Serializable
enum class AppThemeMode(val labelRu: String) {
    SYSTEM("Авто"),
    DARK("Тёмная"),
    LIGHT("Светлая")
}

@Serializable
enum class AccentPreset(val labelRu: String, val swatchHex: Long) {
    EMERALD("Изумруд", 0xFF10B981L),
    VIOLET("Индиго", 0xFF8B5CF6L),
    SKY("Небесный", 0xFF38BDF8L),
    AMBER("Янтарь", 0xFFF59E0BL),
    ROSE("Коралл", 0xFFFB7185L),
    MONO("Монохром", 0xFF94A3B8L)
}

