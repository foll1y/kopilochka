package com.kopilochka.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kopilochka.app.data.backup.BackupManager
import com.kopilochka.app.data.backup.ImportMode
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.data.preferences.UserPreferences
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.data.repository.ExchangeRateRepository
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.domain.model.AccentPreset
import com.kopilochka.app.domain.model.AppThemeMode
import com.kopilochka.app.domain.model.FiatRateSource
import com.kopilochka.app.domain.model.UsdtUsdMode
import com.kopilochka.app.domain.model.UuidGenerator
import com.kopilochka.app.domain.parser.NotificationParserEngine
import com.kopilochka.app.domain.parser.ParseResult
import com.kopilochka.app.domain.rules.RetroactiveMatch
import com.kopilochka.app.service.NotificationProcessor
import com.kopilochka.app.service.ProcessingOutcome
import com.kopilochka.app.worker.RatesSyncWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

data class SettingsUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val categoryRules: List<CategoryRuleEntity> = emptyList(),
    val parserRules: List<ParserRuleEntity> = emptyList(),
    val counterparties: List<CounterpartyEntity> = emptyList(),
    val transactionRules: List<TransactionRuleEntity> = emptyList(),
    val allTransactions: List<TransactionEntity> = emptyList(),
    val rates: List<ExchangeRateEntity> = emptyList(),
    val prefs: UserPreferences = UserPreferences(),
    val isRefreshingRates: Boolean = false,
    val statusMessage: String? = null,
    val lastSimulationResult: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: KopilochkaRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val backupManager: BackupManager,
    private val notificationProcessor: NotificationProcessor
) : ViewModel() {

    private val parserEngine = NotificationParserEngine()
    private val isRefreshingRates = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val lastSimulationResult = MutableStateFlow<String?>(null)
    private val _legacyCleanupCount = MutableStateFlow<Int?>(null)
    val legacyCleanupCount: StateFlow<Int?> = _legacyCleanupCount.asStateFlow()

    private val baseFlow = combine(
        repository.observeAccounts(),
        repository.observeCategories(),
        repository.observeCategoryRules(),
        repository.observeParserRules(),
        repository.observeRates()
    ) { accounts, categories, catRules, parserRules, rates ->
        BaseBundle(accounts, categories, catRules, parserRules, rates)
    }

    private val automationFlow = combine(
        repository.observeCounterparties(),
        repository.observeTransactionRules(),
        repository.observeTransactions().flowOn(Dispatchers.Default)
    ) { counterparties, txRules, allTxs ->
        AutomationBundle(counterparties, txRules, allTxs)
    }

    private val transientFlow = combine(
        isRefreshingRates,
        statusMessage,
        lastSimulationResult
    ) { refreshing, msg, simResult ->
        Triple(refreshing, msg, simResult)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        baseFlow,
        automationFlow,
        prefsRepo.preferences,
        transientFlow
    ) { base, auto, prefs, (refreshing, msg, simResult) ->
        SettingsUiState(
            accounts = base.accounts,
            categories = base.categories,
            categoryRules = base.categoryRules,
            parserRules = base.parserRules,
            counterparties = auto.counterparties,
            transactionRules = auto.transactionRules,
            allTransactions = auto.allTransactions,
            rates = base.rates,
            prefs = prefs,
            isRefreshingRates = refreshing,
            statusMessage = msg,
            lastSimulationResult = simResult
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    private data class BaseBundle(
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val categoryRules: List<CategoryRuleEntity>,
        val parserRules: List<ParserRuleEntity>,
        val rates: List<ExchangeRateEntity>
    )

    private data class AutomationBundle(
        val counterparties: List<CounterpartyEntity>,
        val transactionRules: List<TransactionRuleEntity>,
        val allTransactions: List<TransactionEntity>
    )

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    // --- Backup & Export ---
    fun exportJson(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    backupManager.exportJson(out)
                } ?: error("Не удалось открыть файл для записи")
            }.onSuccess {
                statusMessage.value = "Полный JSON-бэкап успешно сохранён"
            }.onFailure { err ->
                statusMessage.value = "Ошибка экспорта: ${err.message}"
            }
        }
    }

    fun importJson(uri: Uri, mode: ImportMode) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    backupManager.importJson(input, mode)
                } ?: error("Не удалось открыть файл")
            }.onSuccess { summary ->
                val modeName = if (mode == ImportMode.MERGE) "объединено" else "заменено"
                statusMessage.value = "Бэкап импортирован ($modeName): ${summary.transactionsCount} опер., ${summary.categoriesCount} кат."
            }.onFailure { err ->
                statusMessage.value = "Ошибка импорта: ${err.message}"
            }
        }
    }

    fun exportCsv(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    backupManager.exportCsv(out)
                } ?: error("Не удалось открыть файл для записи")
            }.onSuccess {
                statusMessage.value = "CSV-отчёт успешно экспортирован"
            }.onFailure { err ->
                statusMessage.value = "Ошибка экспорта CSV: ${err.message}"
            }
        }
    }

    // --- Accounts / Tracked apps ---
    fun toggleAccountEnabled(account: AccountEntity, enabled: Boolean) {
        viewModelScope.launch { repository.upsertAccount(account.copy(isEnabled = enabled)) }
    }

    fun saveAccount(
        existing: AccountEntity?,
        name: String,
        sourceType: String,
        packageName: String?,
        defaultCurrency: String,
        trackBalance: Boolean
    ) {
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            repository.upsertAccount(
                existing?.copy(
                    name = name.trim(),
                    sourceType = sourceType,
                    packageName = packageName?.trim()?.takeIf { it.isNotEmpty() },
                    defaultCurrency = defaultCurrency.uppercase().trim(),
                    trackBalance = trackBalance,
                    updatedAt = now
                ) ?: AccountEntity(
                    id = UuidGenerator.newId(now),
                    name = name.trim(),
                    sourceType = sourceType,
                    packageName = packageName?.trim()?.takeIf { it.isNotEmpty() },
                    defaultCurrency = defaultCurrency.uppercase().trim().ifEmpty { "VND" },
                    trackBalance = trackBalance,
                    currentBalance = BigDecimal.ZERO,
                    isEnabled = true,
                    sortOrder = 50,
                    createdAt = now,
                    updatedAt = now
                )
            )
            statusMessage.value = "Счёт сохранён"
        }
    }

    fun deleteAccount(id: String) {
        viewModelScope.launch { repository.softDeleteAccount(id) }
    }

    // --- Categories ---
    fun saveCategory(
        existing: CategoryEntity?,
        name: String,
        type: String,
        iconKey: String,
        colorHex: Long
    ) {
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            repository.upsertCategory(
                existing?.copy(
                    name = name.trim(),
                    type = type,
                    iconKey = iconKey,
                    colorHex = colorHex,
                    updatedAt = now
                ) ?: CategoryEntity(
                    id = UuidGenerator.newId(now),
                    name = name.trim(),
                    type = type,
                    iconKey = iconKey,
                    colorHex = colorHex,
                    isSystem = false,
                    sortOrder = 40,
                    createdAt = now,
                    updatedAt = now
                )
            )
            statusMessage.value = "Категория «${name.trim()}» сохранена"
        }
    }

    fun deleteCategory(category: CategoryEntity) {
        if (category.isSystem) return
        viewModelScope.launch {
            repository.deleteCategoryAndReassign(category.id, DefaultIds.CAT_UNCATEGORIZED)
            statusMessage.value = "Категория удалена, операции перенесены в «Без категории»"
        }
    }

    fun saveCategoryRule(categoryId: String, pattern: String, isRegex: Boolean) {
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            repository.upsertCategoryRule(
                CategoryRuleEntity(
                    id = UuidGenerator.newId(now),
                    categoryId = categoryId,
                    pattern = pattern.trim(),
                    isRegex = isRegex,
                    priority = 20,
                    isEnabled = true,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    fun deleteCategoryRule(id: String) {
        viewModelScope.launch { repository.deleteCategoryRule(id) }
    }

    // --- Parser Rules & Simulator ---
    fun toggleParserRule(rule: ParserRuleEntity, enabled: Boolean) {
        viewModelScope.launch { repository.upsertParserRule(rule.copy(isEnabled = enabled)) }
    }

    fun saveParserRule(rule: ParserRuleEntity) {
        viewModelScope.launch {
            repository.upsertParserRule(rule)
            statusMessage.value = "Правило «${rule.name}» сохранено"
        }
    }

    fun deleteParserRule(id: String) {
        viewModelScope.launch { repository.deleteParserRule(id) }
    }

    // --- Counterparties & Legacy Cleanup ---
    fun saveCounterparty(
        existing: CounterpartyEntity?,
        displayName: String,
        accountNumber: String?,
        matchKeyword: String?,
        defaultCategoryId: String?,
        defaultType: String?,
        note: String?,
        applyToPast: Boolean,
        matches: List<RetroactiveMatch>
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val entity = existing?.copy(
                displayName = displayName,
                accountNumber = accountNumber,
                matchKeyword = matchKeyword,
                defaultCategoryId = defaultCategoryId,
                defaultType = defaultType,
                note = note,
                updatedAt = now
            ) ?: CounterpartyEntity(
                id = UuidGenerator.newId(now),
                displayName = displayName,
                accountNumber = accountNumber,
                matchKeyword = matchKeyword,
                defaultCategoryId = defaultCategoryId,
                defaultType = defaultType,
                note = note,
                createdAt = now,
                updatedAt = now
            )
            repository.upsertCounterparty(entity)
            val updated = if (applyToPast && matches.isNotEmpty()) {
                repository.applyRetroactiveMatches(matches)
            } else {
                0
            }
            statusMessage.value = if (updated > 0) {
                "Контрагент «$displayName» сохранён, обновлено операций: $updated"
            } else {
                "Контрагент «$displayName» сохранён"
            }
        }
    }

    fun deleteCounterparty(id: String) {
        viewModelScope.launch {
            repository.deleteCounterparty(id)
            statusMessage.value = "Контрагент удалён"
        }
    }

    fun requestLegacyCleanupPreview() {
        viewModelScope.launch {
            val preview = repository.previewLegacyMerchantCleanup()
            _legacyCleanupCount.value = preview.size
        }
    }

    fun dismissLegacyCleanupPreview() {
        _legacyCleanupCount.value = null
    }

    fun applyLegacyCleanup() {
        _legacyCleanupCount.value = null
        viewModelScope.launch {
            val count = repository.applyLegacyMerchantCleanup()
            statusMessage.value = if (count > 0) {
                "Очищено операций: $count"
            } else {
                "Все названия уже очищены"
            }
        }
    }

    // --- Transaction Rules (non-regex builder) ---
    fun toggleTransactionRule(rule: TransactionRuleEntity, enabled: Boolean) {
        viewModelScope.launch { repository.upsertTransactionRule(rule.copy(isEnabled = enabled)) }
    }

    fun saveTransactionRule(
        rule: TransactionRuleEntity,
        applyToPast: Boolean,
        matches: List<RetroactiveMatch>
    ) {
        viewModelScope.launch {
            repository.upsertTransactionRule(rule)
            val affected = if (applyToPast && matches.isNotEmpty()) {
                repository.applyRetroactiveMatches(matches)
            } else {
                0
            }
            statusMessage.value = when {
                affected > 0 && rule.actionIgnore -> "Правило сохранено, удалено операций: $affected"
                affected > 0 -> "Правило сохранено, обновлено операций: $affected"
                else -> "Правило «${rule.name}» сохранено"
            }
        }
    }

    fun deleteTransactionRule(id: String) {
        viewModelScope.launch {
            repository.deleteTransactionRule(id)
            statusMessage.value = "Правило удалено"
        }
    }

    fun dryRunParse(packageName: String, title: String, text: String) {
        val rules = uiState.value.parserRules
        val res = parserEngine.parse(packageName, title, text, rules)
        lastSimulationResult.value = when (res) {
            is ParseResult.Ignored -> "ИГНОР (правило: ${res.ruleName})"
            is ParseResult.Suggested -> buildString {
                append("ПОДСКАЗКА (${res.reason})\n")
                append("Тип: ${res.type}  •  Сумма: ${res.amount.stripTrailingZeros().toPlainString()} ${res.currency}")
                res.balanceAfter?.let { append("\nБаланс: ${it.stripTrailingZeros().toPlainString()}") }
            }
            ParseResult.Unparsed -> "НЕ РАСПОЗНАНО — попадёт во Входящие"
            is ParseResult.Matched -> buildString {
                append("РАСПОЗНАНО (${res.ruleName})\n")
                append("Тип: ${res.type}  •  Сумма: ${res.amount.stripTrailingZeros().toPlainString()} ${res.currency}")
                res.balanceAfter?.let { append("\nБаланс (SDC): ${it.stripTrailingZeros().toPlainString()}") }
                res.accountNumber?.let { append("\nСчёт (TK): $it") }
                res.note?.let { append("\nНазначение (ND): $it") }
            }
        }
    }

    fun sendSimulationToPipeline(packageName: String, title: String, text: String) {
        viewModelScope.launch {
            val outcome: ProcessingOutcome = notificationProcessor.process(
                packageName = packageName,
                appLabel = packageName.substringAfterLast('.'),
                title = title,
                text = text,
                postTime = System.currentTimeMillis()
            )
            lastSimulationResult.value = "Конвейер: ${outcome.message}"
            statusMessage.value = outcome.message
        }
    }

    // --- Rates Settings ---
    fun setVndSource(source: FiatRateSource) {
        viewModelScope.launch {
            prefsRepo.setVndRateSource(source)
            exchangeRateRepository.applyManualOverrides()
        }
    }

    fun setRubSource(source: FiatRateSource) {
        viewModelScope.launch {
            prefsRepo.setRubRateSource(source)
            exchangeRateRepository.applyManualOverrides()
        }
    }

    fun setUsdtUsdMode(mode: UsdtUsdMode) {
        viewModelScope.launch {
            prefsRepo.setUsdtUsdMode(mode)
            exchangeRateRepository.applyManualOverrides()
        }
    }

    fun setVndSpread(percent: Double) {
        viewModelScope.launch { prefsRepo.setVndSpreadPercent(percent) }
    }

    fun setRubSpread(percent: Double) {
        viewModelScope.launch { prefsRepo.setRubSpreadPercent(percent) }
    }

    fun setManualVnd(rate: BigDecimal) {
        viewModelScope.launch {
            prefsRepo.setManualUsdtToVnd(rate)
            exchangeRateRepository.applyManualOverrides()
        }
    }

    fun setManualRub(rate: BigDecimal) {
        viewModelScope.launch {
            prefsRepo.setManualUsdtToRub(rate)
            exchangeRateRepository.applyManualOverrides()
        }
    }

    fun setSyncInterval(minutes: Int) {
        viewModelScope.launch {
            prefsRepo.setAutoSyncIntervalMinutes(minutes)
            RatesSyncWorker.schedule(context, minutes, replaceExisting = true)
        }
    }

    fun refreshRates() {
        if (isRefreshingRates.value) return
        viewModelScope.launch {
            isRefreshingRates.value = true
            val result = exchangeRateRepository.refreshAllRates()
            statusMessage.value = if (result.errors.isEmpty()) {
                "Курсы обновлены: ${result.updatedCount} пар (${result.vndSourceUsed} / ${result.rubSourceUsed})"
            } else {
                "Частично обновлено: ${result.errors.joinToString("; ")}"
            }
            isRefreshingRates.value = false
        }
    }

    // --- Appearance ---
    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { prefsRepo.setAccentPreset(preset) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setUseDynamicColor(enabled) }
    }

    fun autoBindInstalledPackages(installedPackages: Set<String>) {
        viewModelScope.launch {
            val count = repository.autoBindInstalledPackages(installedPackages)
            statusMessage.value = if (count > 0) {
                "Обновлено пакетов: $count"
            } else {
                "Все установленные банки и биржи уже привязаны"
            }
        }
    }
}
