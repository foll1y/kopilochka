package com.kopilochka.app.data.local

import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import javax.inject.Singleton

object DefaultIds {
    const val ACC_VIETINBANK = "acc_vietinbank"
    const val ACC_CASH_VND = "acc_cash_vnd"
    const val ACC_BINANCE = "acc_binance"
    const val ACC_BYBIT = "acc_bybit"
    const val ACC_LBANK = "acc_lbank"

    const val PKG_VIETINBANK = "com.vietinbank.ipay"
    const val PKG_BINANCE = "com.binance.dev"
    const val PKG_BYBIT = "com.bybit.app"
    const val PKG_LBANK = "com.lbank.android"

    const val CAT_UNCATEGORIZED = "cat_uncategorized"
    const val CAT_TRANSFER = "cat_transfer"
    const val CAT_GROCERIES = "cat_groceries"
    const val CAT_CAFE = "cat_cafe"
    const val CAT_TRANSPORT = "cat_transport"
    const val CAT_HOUSING = "cat_housing"
    const val CAT_TELECOM = "cat_telecom"
    const val CAT_MOMO = "cat_momo"
    const val CAT_SHOPPING = "cat_shopping"
    const val CAT_HEALTH = "cat_health"
    const val CAT_ENTERTAINMENT = "cat_entertainment"
    const val CAT_OTHER_EXPENSE = "cat_other_expense"
    const val CAT_DEPOSIT = "cat_deposit"
    const val CAT_SALARY = "cat_salary"
    const val CAT_OTHER_INCOME = "cat_other_income"
}

@Singleton
class DatabaseSeeder @Inject constructor(
    private val database: KopilochkaDatabase
) : SeedEnsure {
    private val mutex = Mutex()

    @Volatile
    private var seeded = false

    override suspend fun ensureSeeded(force: Boolean) {
        if (seeded && !force) return
        mutex.withLock {
            if (seeded && !force) return
            val now = System.currentTimeMillis()
            database.accountDao().insertIgnoreAll(defaultAccounts(now))
            database.categoryDao().insertIgnoreAll(defaultCategories(now))
            database.categoryRuleDao().insertIgnoreAll(defaultCategoryRules(now))
            database.parserRuleDao().insertIgnoreAll(defaultParserRules(now))
            val existingBybitPay = database.parserRuleDao().getById("prule_bybit_pay")
            if (existingBybitPay != null &&
                existingBybitPay.isBuiltIn &&
                existingBybitPay.deletedAt == null &&
                existingBybitPay.regexPattern == LEGACY_BYBIT_PAY_REGEX
            ) {
                database.parserRuleDao().upsert(
                    existingBybitPay.copy(regexPattern = CURRENT_BYBIT_PAY_REGEX, updatedAt = now)
                )
            }
            database.exchangeRateDao().insertIgnoreAll(defaultExchangeRates(now))
            seeded = true
        }
    }

    companion object {
        private const val LEGACY_BYBIT_PAY_REGEX =
            """(?i)(?:vietqr|qr|bybit pay|bybit card|payment|paid|оплат[аи]|покупк[аи])[\s\S]{0,60}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b"""
        private const val CURRENT_BYBIT_PAY_REGEX =
            """(?iu)\A(?![\s\S]*(?:cashback|reward\s+points?|redeem|refund|revers|declined|failed|кэшбэк|кешбэк|возврат|отклон))[\s\S]*?(?:vietqr|qr|bybit pay|bybit card|payment|paid|оплат[аи]|покупк[аи])[\s\S]{0,80}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b"""

        fun defaultAccounts(now: Long): List<AccountEntity> = listOf(
            AccountEntity(
                id = DefaultIds.ACC_VIETINBANK,
                name = "VietinBank",
                sourceType = "BANK",
                packageName = DefaultIds.PKG_VIETINBANK,
                defaultCurrency = "VND",
                trackBalance = true,
                currentBalance = BigDecimal.ZERO,
                isEnabled = true,
                sortOrder = 1,
                createdAt = now,
                updatedAt = now
            ),
            AccountEntity(
                id = DefaultIds.ACC_CASH_VND,
                name = "Наличные VND",
                sourceType = "CASH",
                packageName = null,
                defaultCurrency = "VND",
                trackBalance = true,
                currentBalance = BigDecimal.ZERO,
                isEnabled = true,
                sortOrder = 2,
                createdAt = now,
                updatedAt = now
            ),
            AccountEntity(
                id = DefaultIds.ACC_BINANCE,
                name = "Binance",
                sourceType = "EXCHANGE",
                packageName = DefaultIds.PKG_BINANCE,
                defaultCurrency = "USDT",
                trackBalance = false,
                currentBalance = BigDecimal.ZERO,
                isEnabled = true,
                sortOrder = 3,
                createdAt = now,
                updatedAt = now
            ),
            AccountEntity(
                id = DefaultIds.ACC_BYBIT,
                name = "Bybit",
                sourceType = "EXCHANGE",
                packageName = DefaultIds.PKG_BYBIT,
                defaultCurrency = "USDT",
                trackBalance = false,
                currentBalance = BigDecimal.ZERO,
                isEnabled = true,
                sortOrder = 4,
                createdAt = now,
                updatedAt = now
            ),
            AccountEntity(
                id = DefaultIds.ACC_LBANK,
                name = "LBank",
                sourceType = "EXCHANGE",
                packageName = DefaultIds.PKG_LBANK,
                defaultCurrency = "USDT",
                trackBalance = false,
                currentBalance = BigDecimal.ZERO,
                isEnabled = true,
                sortOrder = 5,
                createdAt = now,
                updatedAt = now
            )
        )

        fun defaultCategories(now: Long): List<CategoryEntity> = listOf(
            CategoryEntity(DefaultIds.CAT_UNCATEGORIZED, "Без категории", "ANY", "help", 0xFF64748BL, true, 99, now, now),
            CategoryEntity(DefaultIds.CAT_TRANSFER, "Перевод / P2P", "TRANSFER", "swap", 0xFF0EA5E9L, true, 98, now, now),
            // Expenses
            CategoryEntity(DefaultIds.CAT_GROCERIES, "Продукты", "EXPENSE", "shopping_cart", 0xFF16A34AL, false, 1, now, now),
            CategoryEntity(DefaultIds.CAT_CAFE, "Кафе и еда", "EXPENSE", "restaurant", 0xFFF97316L, false, 2, now, now),
            CategoryEntity(DefaultIds.CAT_TRANSPORT, "Транспорт / Grab", "EXPENSE", "directions_car", 0xFF22C55EL, false, 3, now, now),
            CategoryEntity(DefaultIds.CAT_HOUSING, "Жильё и коммуналка", "EXPENSE", "home", 0xFF6366F1L, false, 4, now, now),
            CategoryEntity(DefaultIds.CAT_TELECOM, "Связь и подписки", "EXPENSE", "phone", 0xFF8B5CF6L, false, 5, now, now),
            CategoryEntity(DefaultIds.CAT_MOMO, "MoMo / Кошельки", "EXPENSE", "wallet", 0xFFEC4899L, false, 6, now, now),
            CategoryEntity(DefaultIds.CAT_SHOPPING, "Покупки", "EXPENSE", "shopping_bag", 0xFFEAB308L, false, 7, now, now),
            CategoryEntity(DefaultIds.CAT_HEALTH, "Здоровье", "EXPENSE", "medical", 0xFFEF4444L, false, 8, now, now),
            CategoryEntity(DefaultIds.CAT_ENTERTAINMENT, "Развлечения", "EXPENSE", "movie", 0xFF06B6D4L, false, 9, now, now),
            CategoryEntity(DefaultIds.CAT_OTHER_EXPENSE, "Прочее", "EXPENSE", "category", 0xFF78716CL, false, 10, now, now),
            // Income
            CategoryEntity(DefaultIds.CAT_DEPOSIT, "Депозиты / Поступления", "INCOME", "south_west", 0xFF10B981L, false, 20, now, now),
            CategoryEntity(DefaultIds.CAT_SALARY, "Зарплата / Фриланс", "INCOME", "work", 0xFF0F766EL, false, 21, now, now),
            CategoryEntity(DefaultIds.CAT_OTHER_INCOME, "Прочий доход", "INCOME", "trending_up", 0xFF14B8A6L, false, 22, now, now)
        )

        fun defaultCategoryRules(now: Long): List<CategoryRuleEntity> = listOf(
            CategoryRuleEntity("crule_momo", DefaultIds.CAT_MOMO, "MoMo", false, 10, true, now, now),
            CategoryRuleEntity("crule_grab", DefaultIds.CAT_TRANSPORT, "GRAB", false, 20, true, now, now),
            CategoryRuleEntity("crule_groceries", DefaultIds.CAT_GROCERIES, "WINMART|CIRCLE K|BACH HOA|COOPMART|AEON|LOTTE", true, 30, true, now, now),
            CategoryRuleEntity("crule_cafe", DefaultIds.CAT_CAFE, "HIGHLANDS|STARBUCKS|PHUC LONG|CAFE|COFFEE", true, 40, true, now, now),
            CategoryRuleEntity("crule_telecom", DefaultIds.CAT_TELECOM, "VIETTEL|MOBIFONE|VINAPHONE|FPT", true, 50, true, now, now)
        )

        fun defaultParserRules(now: Long): List<ParserRuleEntity> = listOf(
            // VietinBank
            ParserRuleEntity(
                id = "prule_vietinbank_main",
                name = "VietinBank iPay (полный)",
                packageName = DefaultIds.PKG_VIETINBANK,
                action = "MATCH",
                transactionType = "AUTO",
                regexPattern = """VietinBank:(\d{2}/\d{2}/\d{4}\s+\d{2}:\d{2})[\s\S]*?TK:(\S+)[\s\S]*?GD:([+-])([\d,]+(?:\.\d+)?)\s*([A-Z]{3})(?:[\s\S]*?SDC:([\d,]+(?:\.\d+)?)\s*[A-Z]{3})?(?:[\s\S]*?ND:([^\r\n]+))?""",
                amountGroup = 4,
                currencyGroup = 5,
                signGroup = 3,
                balanceGroup = 6,
                accountNumberGroup = 2,
                noteGroup = 7,
                dateGroup = 1,
                dateFormat = "dd/MM/yyyy HH:mm",
                priority = 10,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_vietinbank_fallback",
                name = "VietinBank iPay (резервный)",
                packageName = DefaultIds.PKG_VIETINBANK,
                action = "MATCH",
                transactionType = "AUTO",
                regexPattern = """GD:([+-])([\d,]+(?:\.\d+)?)\s*([A-Z]{3})(?:[\s\S]*?SDC:([\d,]+(?:\.\d+)?)\s*[A-Z]{3})?(?:[\s\S]*?ND:([^\r\n]+))?""",
                amountGroup = 2,
                currencyGroup = 3,
                signGroup = 1,
                balanceGroup = 4,
                noteGroup = 5,
                priority = 20,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            // Binance
            ParserRuleEntity(
                id = "prule_binance_ignore",
                name = "Binance — фильтр шума",
                packageName = DefaultIds.PKG_BINANCE,
                action = "IGNORE",
                transactionType = "AUTO",
                regexPattern = """(?i)(?:price alert|unread message|непрочитан|promotion|launchpool|new listing|уведомление о цене|login|вход в аккаунт|verification code|код подтверждения)""",
                priority = 5,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_binance_vietqr",
                name = "Binance VietQR",
                packageName = DefaultIds.PKG_BINANCE,
                action = "MATCH",
                transactionType = "EXPENSE",
                regexPattern = """(?i)you made a payment of\s+([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\s+via\s+(VietQR[^\r\n.]*)""",
                amountGroup = 1,
                currencyGroup = 2,
                noteGroup = 3,
                priority = 10,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_binance_deposit",
                name = "Binance — депозит",
                packageName = DefaultIds.PKG_BINANCE,
                action = "MATCH",
                transactionType = "INCOME",
                regexPattern = """(?i)(?:deposit(?:ed)?|зачислен[оа]?|пополнен[иея]+)[\s\S]{0,80}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 20,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_binance_withdraw",
                name = "Binance — вывод",
                packageName = DefaultIds.PKG_BINANCE,
                action = "MATCH",
                transactionType = "EXPENSE",
                regexPattern = """(?i)(?:withdraw(?:al|n)?|вывод|выведен[оа]?|списан[оа]?)[\s\S]{0,80}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 30,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_binance_pay",
                name = "Binance Pay / QR (резерв)",
                packageName = DefaultIds.PKG_BINANCE,
                action = "MATCH",
                transactionType = "EXPENSE",
                regexPattern = """(?i)(?:paid|payment|оплат[аи])[\s\S]{0,60}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 40,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            // Bybit
            ParserRuleEntity(
                id = "prule_bybit_ignore",
                name = "Bybit — фильтр шума",
                packageName = DefaultIds.PKG_BYBIT,
                action = "IGNORE",
                transactionType = "AUTO",
                regexPattern = """(?i)(?:\[P2P\]\s*unread message|непрочитанные сообщения|price alert|ценовой алерт|campaign|airdrop|launchpool|login|verification code|код подтверждения|новое сообщение|бонус)""",
                priority = 5,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_bybit_cashback",
                name = "Bybit — кэшбэк",
                packageName = DefaultIds.PKG_BYBIT,
                action = "MATCH",
                transactionType = "INCOME",
                regexPattern = """(?iu)(?:cashback|reward\s+points?|кэшбэк|кешбэк)[\s\S]{0,160}?(?:redeemed\s+into|credited|received|зачислен[а-яА-ЯёЁ]*|начислен[а-яА-ЯёЁ]*|получен[а-яА-ЯёЁ]*)[\s\S]{0,20}?[~≈]?\s*([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 8,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_bybit_pay",
                name = "Bybit QR / Pay / Card",
                packageName = DefaultIds.PKG_BYBIT,
                action = "MATCH",
                transactionType = "EXPENSE",
                regexPattern = CURRENT_BYBIT_PAY_REGEX,
                amountGroup = 1,
                currencyGroup = 2,
                priority = 10,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_bybit_deposit",
                name = "Bybit — депозит",
                packageName = DefaultIds.PKG_BYBIT,
                action = "MATCH",
                transactionType = "INCOME",
                regexPattern = """(?i)(?:deposit|депозит|пополнен[иея]+|зачислен[оа]?|получен[оа]?)[\s\S]{0,80}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 20,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_bybit_withdraw",
                name = "Bybit — вывод",
                packageName = DefaultIds.PKG_BYBIT,
                action = "MATCH",
                transactionType = "EXPENSE",
                regexPattern = """(?i)(?:withdraw(?:al|n)?|вывод|выведен[оа]?|отправлен[оа]?)[\s\S]{0,80}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 30,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            // LBank
            ParserRuleEntity(
                id = "prule_lbank_ignore",
                name = "LBank — фильтр шума",
                packageName = DefaultIds.PKG_LBANK,
                action = "IGNORE",
                transactionType = "AUTO",
                regexPattern = """(?i)(?:price alert|unread|login|verification code|promotion|airdrop|listing|код подтверждения)""",
                priority = 5,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_lbank_deposit",
                name = "LBank — депозит",
                packageName = DefaultIds.PKG_LBANK,
                action = "MATCH",
                transactionType = "INCOME",
                regexPattern = """(?i)(?:deposit|депозит|пополнен[иея]+|зачислен[оа]?|credited)[\s\S]{0,80}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 10,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            ),
            ParserRuleEntity(
                id = "prule_lbank_withdraw",
                name = "LBank — вывод / оплата",
                packageName = DefaultIds.PKG_LBANK,
                action = "MATCH",
                transactionType = "EXPENSE",
                regexPattern = """(?i)(?:withdraw(?:al|n)?|вывод|выведен[оа]?|payment|paid|оплат[аи])[\s\S]{0,80}?([\d,]+(?:\.\d+)?)\s*([A-Z]{2,10})\b""",
                amountGroup = 1,
                currencyGroup = 2,
                priority = 20,
                isEnabled = true,
                isBuiltIn = true,
                createdAt = now,
                updatedAt = now
            )
        )

        private fun rate(code: String, usdtPerUnit: String?, unitsPerUsdt: String?, now: Long): ExchangeRateEntity {
            val uPer = usdtPerUnit?.let { BigDecimal(it) }
                ?: BigDecimal.ONE.divide(BigDecimal(unitsPerUsdt!!), 12, RoundingMode.HALF_UP)
            val perU = unitsPerUsdt?.let { BigDecimal(it) }
                ?: BigDecimal.ONE.divide(BigDecimal(usdtPerUnit!!), 12, RoundingMode.HALF_UP)
            return ExchangeRateEntity(
                currencyCode = code,
                usdtPerUnit = uPer,
                unitsPerUsdt = perU,
                source = "SEED",
                updatedAt = now
            )
        }

        fun defaultExchangeRates(now: Long): List<ExchangeRateEntity> = listOf(
            rate("USDT", "1", "1", now),
            rate("USD", null, "1.0", now),
            rate("VND", null, "26300", now),
            rate("RUB", null, "83.5", now),
            rate("USDC", "1.0", null, now),
            rate("BTC", "47000", null, now),
            rate("ETH", "1600", null, now),
            rate("SOL", "60", null, now),
            rate("TON", "1.6", null, now),
            rate("BNB", "450", null, now),
            rate("TRX", "0.28", null, now),
            rate("XRP", "0.80", null, now)
        )
    }
}
