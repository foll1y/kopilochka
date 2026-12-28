package com.kopilochka.app.data.backup

import androidx.room.withTransaction
import com.kopilochka.app.BuildConfig
import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.KopilochkaDatabase
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.data.preferences.UserPreferences
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.currency.RateSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
enum class ImportMode {
    REPLACE_ALL,
    MERGE
}

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 3,
    val exportedAt: Long = System.currentTimeMillis(),
    val appVersion: String = "1.3.0",
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val categoryRules: List<CategoryRuleEntity> = emptyList(),
    val parserRules: List<ParserRuleEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val rawNotifications: List<RawNotificationEntity> = emptyList(),
    val exchangeRates: List<ExchangeRateEntity> = emptyList(),
    val counterparties: List<CounterpartyEntity> = emptyList(),
    val transactionRules: List<TransactionRuleEntity> = emptyList(),
    val preferences: UserPreferences? = null
)

data class ImportSummary(
    val accountsCount: Int,
    val categoriesCount: Int,
    val categoryRulesCount: Int,
    val parserRulesCount: Int,
    val transactionsCount: Int,
    val rawNotificationsCount: Int,
    val counterpartiesCount: Int = 0,
    val transactionRulesCount: Int = 0
)

object BackupMerger {
    /**
     * Last-Write-Wins merge by entity ID and updatedAt timestamp.
     * Preserves soft-delete tombstones (deletedAt != null) if newer.
     */
    fun <T> mergeByUpdatedAt(
        local: List<T>,
        incoming: List<T>,
        idSelector: (T) -> String,
        updatedAtSelector: (T) -> Long
    ): List<T> {
        val map = LinkedHashMap<String, T>(local.size + incoming.size)
        for (item in local) {
            map[idSelector(item)] = item
        }
        for (item in incoming) {
            val id = idSelector(item)
            val existing = map[id]
            if (existing == null || updatedAtSelector(item) >= updatedAtSelector(existing)) {
                map[id] = item
            }
        }
        return map.values.toList()
    }

    /**
     * Reconciles tracked account balances after LWW MERGE so that newly merged/deleted
     * transactions relative to the winning account snapshot are reflected in currentBalance.
     * For BANK accounts (whose balance is synced via SDC), only transactions strictly newer
     * than the winning account's updatedAt are applied so newer bank balances are never rolled back.
     */
    fun reconcileMergedAccountBalances(
        localAccounts: List<AccountEntity>,
        incomingAccounts: List<AccountEntity>,
        mergedAccounts: List<AccountEntity>,
        localTransactions: List<TransactionEntity>,
        incomingTransactions: List<TransactionEntity>,
        mergedTransactions: List<TransactionEntity>
    ): List<AccountEntity> {
        val localAccById = localAccounts.associateBy { it.id }
        val incomingAccById = incomingAccounts.associateBy { it.id }
        val localTxById = localTransactions.associateBy { it.id }
        val incomingTxById = incomingTransactions.associateBy { it.id }

        fun effectiveDelta(tx: TransactionEntity?, accountId: String, currency: String): java.math.BigDecimal {
            if (tx == null || tx.deletedAt != null) return java.math.BigDecimal.ZERO
            if (tx.accountId != accountId || !tx.originalCurrency.equals(currency, ignoreCase = true)) {
                return java.math.BigDecimal.ZERO
            }
            return when (tx.type) {
                "EXPENSE" -> tx.originalAmount.negate()
                "INCOME" -> tx.originalAmount
                else -> java.math.BigDecimal.ZERO
            }
        }

        return mergedAccounts.map { acc ->
            if (!acc.trackBalance || acc.deletedAt != null) return@map acc
            val localAcc = localAccById[acc.id]
            val incomingAcc = incomingAccById[acc.id]
            val winnerFromLocal = localAcc != null && (incomingAcc == null || localAcc.updatedAt > incomingAcc.updatedAt)
            val baselineTxById = if (winnerFromLocal) localTxById else incomingTxById
            val isBank = acc.sourceType.equals("BANK", ignoreCase = true)

            var netDelta = java.math.BigDecimal.ZERO
            val allTxIds = (baselineTxById.keys + mergedTransactions.map { it.id }).toSet()
            val mergedTxById = mergedTransactions.associateBy { it.id }

            for (txId in allTxIds) {
                val baseTx = baselineTxById[txId]
                val finalTx = mergedTxById[txId]
                val baseDelta = effectiveDelta(baseTx, acc.id, acc.defaultCurrency)
                val finalDelta = effectiveDelta(finalTx, acc.id, acc.defaultCurrency)
                val diff = finalDelta.subtract(baseDelta)
                if (diff.compareTo(java.math.BigDecimal.ZERO) == 0) continue

                val txTs = finalTx?.timestamp ?: baseTx?.timestamp ?: 0L
                if (isBank && txTs <= acc.updatedAt) continue

                netDelta = netDelta.add(diff)
            }

            if (netDelta.compareTo(java.math.BigDecimal.ZERO) == 0) {
                acc
            } else {
                acc.copy(currentBalance = acc.currentBalance.add(netDelta))
            }
        }
    }
}

object CsvExporter {
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val formulaPrefixes = charArrayOf('=', '+', '-', '@', '\t', '\r')

    fun buildCsv(
        transactions: List<TransactionEntity>,
        accounts: Map<String, AccountEntity>,
        categories: Map<String, CategoryEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val sb = StringBuilder()
        // UTF-8 BOM for clean Excel/Sheets Cyrillic display
        sb.append('\uFEFF')
        sb.append("Дата,Тип,Счёт,Категория,Исходная сумма,Валюта,USD,RUB,VND,Контрагент,Заметка,Источник\r\n")

        val sorted = transactions.filter { it.deletedAt == null }.sortedByDescending { it.timestamp }
        for (tx in sorted) {
            val dateStr = Instant.ofEpochMilli(tx.timestamp).atZone(zoneId).format(dateFormatter)
            val accountName = sanitizeFormula(accounts[tx.accountId]?.name ?: tx.accountId)
            val categoryName = sanitizeFormula(categories[tx.categoryId]?.name ?: tx.categoryId)
            val converted = CurrencyConverter.convert(
                amount = tx.originalAmount,
                currency = tx.originalCurrency,
                snapshot = RateSnapshot(
                    rateToUsdt = tx.rateToUsdt,
                    usdtToUsd = tx.usdtToUsd,
                    usdtToRub = tx.usdtToRub,
                    usdtToVnd = tx.usdtToVnd
                )
            )
            val row = listOf(
                dateStr,
                tx.type,
                accountName,
                categoryName,
                tx.originalAmount.stripTrailingZeros().toPlainString(),
                tx.originalCurrency,
                converted.usd.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                converted.rub.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                converted.vnd.setScale(0, RoundingMode.HALF_UP).toPlainString(),
                sanitizeFormula(tx.merchant.orEmpty()),
                sanitizeFormula(tx.note.orEmpty()),
                tx.source
            )
            sb.append(row.joinToString(",") { escape(it) })
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun sanitizeFormula(value: String): String {
        return if (value.isNotEmpty() && value[0] in formulaPrefixes) {
            "'$value"
        } else {
            value
        }
    }

    fun escape(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}

@Singleton
class BackupManager @Inject constructor(
    private val database: KopilochkaDatabase,
    private val databaseSeeder: DatabaseSeeder,
    private val prefsRepo: UserPreferencesRepository,
    private val json: Json
) {
    suspend fun buildPayload(): BackupPayload = withContext(Dispatchers.IO) {
        databaseSeeder.ensureSeeded()
        val prefs = prefsRepo.current()
        database.withTransaction {
            BackupPayload(
                schemaVersion = 3,
                exportedAt = System.currentTimeMillis(),
                appVersion = BuildConfig.VERSION_NAME,
                accounts = database.accountDao().getAllIncludingDeleted(),
                categories = database.categoryDao().getAllIncludingDeleted(),
                categoryRules = database.categoryRuleDao().getAllIncludingDeleted(),
                parserRules = database.parserRuleDao().getAllIncludingDeleted(),
                transactions = database.transactionDao().getAllIncludingDeleted(),
                rawNotifications = database.rawNotificationDao().getAllIncludingDeleted(),
                exchangeRates = database.exchangeRateDao().getAll(),
                counterparties = database.counterpartyDao().getAllIncludingDeleted(),
                transactionRules = database.transactionRuleDao().getAllIncludingDeleted(),
                preferences = prefs
            )
        }
    }

    suspend fun exportJsonString(): String {
        return json.encodeToString(BackupPayload.serializer(), buildPayload())
    }

    suspend fun exportJson(outputStream: OutputStream) = withContext(Dispatchers.IO) {
        val text = exportJsonString()
        outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(text)
        }
    }

    suspend fun importJson(inputStream: InputStream, mode: ImportMode): ImportSummary =
        withContext(Dispatchers.IO) {
            val content = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            importJsonString(content, mode)
        }

    suspend fun importJsonString(content: String, mode: ImportMode): ImportSummary =
        withContext(Dispatchers.IO) {
            val payload = json.decodeFromString(BackupPayload.serializer(), content)
            val summary = database.withTransaction {
                when (mode) {
                    ImportMode.REPLACE_ALL -> {
                        database.transactionDao().deleteAll()
                        database.rawNotificationDao().deleteAll()
                        database.categoryRuleDao().deleteAll()
                        database.parserRuleDao().deleteAll()
                        database.counterpartyDao().deleteAll()
                        database.transactionRuleDao().deleteAll()
                        database.categoryDao().deleteAll()
                        database.accountDao().deleteAll()
                        database.exchangeRateDao().deleteAll()

                        database.accountDao().upsertAll(payload.accounts)
                        database.categoryDao().upsertAll(payload.categories)
                        database.categoryRuleDao().upsertAll(payload.categoryRules)
                        database.parserRuleDao().upsertAll(payload.parserRules)
                        database.counterpartyDao().upsertAll(payload.counterparties)
                        database.transactionRuleDao().upsertAll(payload.transactionRules)
                        database.rawNotificationDao().upsertAll(payload.rawNotifications)
                        database.transactionDao().upsertAll(payload.transactions)
                        database.exchangeRateDao().upsertAll(payload.exchangeRates)

                        ImportSummary(
                            accountsCount = payload.accounts.size,
                            categoriesCount = payload.categories.size,
                            categoryRulesCount = payload.categoryRules.size,
                            parserRulesCount = payload.parserRules.size,
                            transactionsCount = payload.transactions.size,
                            rawNotificationsCount = payload.rawNotifications.size,
                            counterpartiesCount = payload.counterparties.size,
                            transactionRulesCount = payload.transactionRules.size
                        )
                    }

                    ImportMode.MERGE -> {
                        val localAccounts = database.accountDao().getAllIncludingDeleted()
                        val localTxs = database.transactionDao().getAllIncludingDeleted()

                        val mergedAccountsRaw = BackupMerger.mergeByUpdatedAt(
                            localAccounts,
                            payload.accounts,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedCategories = BackupMerger.mergeByUpdatedAt(
                            database.categoryDao().getAllIncludingDeleted(),
                            payload.categories,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedCatRules = BackupMerger.mergeByUpdatedAt(
                            database.categoryRuleDao().getAllIncludingDeleted(),
                            payload.categoryRules,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedParserRules = BackupMerger.mergeByUpdatedAt(
                            database.parserRuleDao().getAllIncludingDeleted(),
                            payload.parserRules,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedCounterparties = BackupMerger.mergeByUpdatedAt(
                            database.counterpartyDao().getAllIncludingDeleted(),
                            payload.counterparties,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedTxRules = BackupMerger.mergeByUpdatedAt(
                            database.transactionRuleDao().getAllIncludingDeleted(),
                            payload.transactionRules,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedRaw = BackupMerger.mergeByUpdatedAt(
                            database.rawNotificationDao().getAllIncludingDeleted(),
                            payload.rawNotifications,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedTx = BackupMerger.mergeByUpdatedAt(
                            localTxs,
                            payload.transactions,
                            { it.id },
                            { it.updatedAt }
                        )
                        val mergedAccounts = BackupMerger.reconcileMergedAccountBalances(
                            localAccounts = localAccounts,
                            incomingAccounts = payload.accounts,
                            mergedAccounts = mergedAccountsRaw,
                            localTransactions = localTxs,
                            incomingTransactions = payload.transactions,
                            mergedTransactions = mergedTx
                        )
                        val mergedRates = BackupMerger.mergeByUpdatedAt(
                            database.exchangeRateDao().getAll(),
                            payload.exchangeRates,
                            { it.currencyCode },
                            { it.updatedAt }
                        )

                        database.accountDao().upsertAll(mergedAccounts)
                        database.categoryDao().upsertAll(mergedCategories)
                        database.categoryRuleDao().upsertAll(mergedCatRules)
                        database.parserRuleDao().upsertAll(mergedParserRules)
                        database.counterpartyDao().upsertAll(mergedCounterparties)
                        database.transactionRuleDao().upsertAll(mergedTxRules)
                        database.rawNotificationDao().upsertAll(mergedRaw)
                        database.transactionDao().upsertAll(mergedTx)
                        database.exchangeRateDao().upsertAll(mergedRates)

                        ImportSummary(
                            accountsCount = mergedAccounts.size,
                            categoriesCount = mergedCategories.size,
                            categoryRulesCount = mergedCatRules.size,
                            parserRulesCount = mergedParserRules.size,
                            transactionsCount = mergedTx.size,
                            rawNotificationsCount = mergedRaw.size,
                            counterpartiesCount = mergedCounterparties.size,
                            transactionRulesCount = mergedTxRules.size
                        )
                    }
                }
            }
            if (mode == ImportMode.REPLACE_ALL) {
                databaseSeeder.ensureSeeded(force = true)
                payload.preferences?.let { prefsRepo.restorePreferences(it) }
            }
            summary
        }

    suspend fun exportCsv(outputStream: OutputStream) = withContext(Dispatchers.IO) {
        val txs = database.transactionDao().getAllIncludingDeleted()
        val accounts = database.accountDao().getAllIncludingDeleted().associateBy { it.id }
        val categories = database.categoryDao().getAllIncludingDeleted().associateBy { it.id }
        val csv = CsvExporter.buildCsv(txs, accounts, categories)
        outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(csv)
        }
    }
}
