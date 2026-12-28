package com.kopilochka.app.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.data.preferences.UserPreferences
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.data.repository.ExchangeRateRepository
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.domain.currency.ConvertedAmounts
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.RateCalculationMode
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import com.kopilochka.app.domain.rules.RetroactiveMatch
import com.kopilochka.app.domain.rules.TransactionRuleEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

enum class HeroMetric(val labelRu: String) {
    EXPENSE("Расходы"),
    INCOME("Доходы"),
    NET("Итог (баланс)")
}

data class TransactionUiItem(
    val entity: TransactionEntity,
    val account: AccountEntity?,
    val category: CategoryEntity?,
    val converted: ConvertedAmounts,
    val missingRate: Boolean = false
)

data class TransferSuggestionUi(
    val primary: TransactionEntity,
    val paired: TransactionEntity,
    val primaryAccountName: String,
    val pairedAccountName: String
)

data class PostEditRuleSuggestion(
    val editedTxId: String,
    val sourceAccountId: String,
    val counterpartyAccount: String?,
    val suggestedKeyword: String?,
    val useAccountMatch: Boolean,
    val newMerchant: String?,
    val newCategoryId: String?,
    val newType: TransactionType?,
    val matchingPast: List<RetroactiveMatch>
)

data class FeedUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val displayCurrency: DisplayCurrency = DisplayCurrency.VND,
    val rateMode: RateCalculationMode = RateCalculationMode.AT_TRANSACTION_TIME,
    val heroMetric: HeroMetric = HeroMetric.EXPENSE,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val filterAccountId: String? = null,
    val filterType: TransactionType? = null,
    val monthlyIncome: BigDecimal = BigDecimal.ZERO,
    val monthlyExpense: BigDecimal = BigDecimal.ZERO,
    val usdtToVnd: BigDecimal = BigDecimal("26300"),
    val usdtToRub: BigDecimal = BigDecimal("83.5"),
    val vndSource: String = "SEED",
    val rubSource: String = "SEED",
    val ratesAreApproximate: Boolean = false,
    val ratesMap: Map<String, ExchangeRateEntity> = emptyMap(),
    val isRefreshingRates: Boolean = false,
    val statusMessage: String? = null,
    val trackedAccounts: List<AccountEntity> = emptyList(),
    val allAccounts: List<AccountEntity> = emptyList(),
    val allCategories: List<CategoryEntity> = emptyList(),
    val counterparties: List<CounterpartyEntity> = emptyList(),
    val groupedTransactions: Map<LocalDate, List<TransactionUiItem>> = emptyMap(),
    val dayExpenseTotals: Map<LocalDate, BigDecimal> = emptyMap(),
    val dayFilteredTotals: Map<LocalDate, BigDecimal> = emptyMap(),
    val transferSuggestions: List<TransferSuggestionUi> = emptyList(),
    val pendingRuleSuggestion: PostEditRuleSuggestion? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FeedViewModel @Inject constructor(
    private val repository: KopilochkaRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
    private val prefsRepo: UserPreferencesRepository
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val heroMetric = MutableStateFlow(HeroMetric.EXPENSE)
    private val searchState = MutableStateFlow(SearchFilterState())
    private val isRefreshing = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val pendingRuleSuggestion = MutableStateFlow<PostEditRuleSuggestion?>(null)
    private val _editorTransactions = MutableStateFlow<List<TransactionEntity>>(emptyList())
    val editorTransactions: StateFlow<List<TransactionEntity>> = _editorTransactions.asStateFlow()

    private var cachedSuggestionTxs: List<TransactionEntity> = emptyList()

    private data class SearchFilterState(
        val open: Boolean = false,
        val query: String = "",
        val accountId: String? = null
    )

    private data class FeedDataBundle(
        val transactions: List<TransactionEntity>,
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val counterparties: List<CounterpartyEntity>,
        val rates: Map<String, ExchangeRateEntity>,
        val prefs: UserPreferences
    )

    private val monthTransactionsFlow = selectedMonth.flatMapLatest { month ->
        val zone = ZoneId.systemDefault()
        val startMs = month.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = month.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        repository.observeTransactionsBetween(startMs, endMs)
    }

    private val metaFlow = combine(
        repository.observeAccounts(),
        repository.observeCategories(),
        repository.observeCounterparties(),
        repository.observeRates(),
        prefsRepo.preferences
    ) { accounts, categories, counterparties, rates, prefs ->
        MetaBundle(accounts, categories, counterparties, rates.associateBy { it.currencyCode.uppercase() }, prefs)
    }

    private data class MetaBundle(
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val counterparties: List<CounterpartyEntity>,
        val rates: Map<String, ExchangeRateEntity>,
        val prefs: UserPreferences
    )

    private val dataFlow = combine(
        monthTransactionsFlow,
        metaFlow
    ) { txs, meta ->
        FeedDataBundle(
            transactions = txs,
            accounts = meta.accounts,
            categories = meta.categories,
            counterparties = meta.counterparties,
            rates = meta.rates,
            prefs = meta.prefs
        )
    }

    private val transientUiFlow = combine(
        isRefreshing,
        statusMessage,
        pendingRuleSuggestion
    ) { refreshing, message, suggestion ->
        Triple(refreshing, message, suggestion)
    }

    val uiState: StateFlow<FeedUiState> = combine(
        dataFlow,
        selectedMonth,
        heroMetric,
        searchState,
        transientUiFlow
    ) { bundle, month, metric, filter, (refreshing, message, suggestion) ->
        val zone = ZoneId.systemDefault()
        val accountsById = bundle.accounts.associateBy { it.id }
        val categoriesById = bundle.categories.associateBy { it.id }
        val txsById = bundle.transactions.associateBy { it.id }
        val activeTypeFilter = bundle.prefs.feedTypeFilter

        val monthTxs = bundle.transactions.filter { tx ->
            val ym = YearMonth.from(Instant.ofEpochMilli(tx.timestamp).atZone(zone))
            ym == month
        }

        val allMonthItems = monthTxs.map { tx ->
            TransactionUiItem(
                entity = tx,
                account = accountsById[tx.accountId],
                category = categoriesById[tx.categoryId],
                converted = CurrencyConverter.convertTransaction(tx, bundle.prefs.rateMode, bundle.rates),
                missingRate = CurrencyConverter.hasMissingRate(tx, bundle.prefs.rateMode, bundle.rates)
            )
        }

        var income = BigDecimal.ZERO
        var expense = BigDecimal.ZERO
        for (item in allMonthItems) {
            when (item.entity.type) {
                TransactionType.INCOME.name -> income = income.add(item.converted.get(bundle.prefs.displayCurrency))
                TransactionType.EXPENSE.name -> expense = expense.add(item.converted.get(bundle.prefs.displayCurrency))
            }
        }

        val query = filter.query.trim().lowercase()
        val visibleItems = allMonthItems.filter { item ->
            val matchesAccount = filter.accountId == null || item.entity.accountId == filter.accountId
            val matchesType = activeTypeFilter == null || item.entity.type == activeTypeFilter.name
            val matchesQuery = query.isEmpty() ||
                item.entity.merchant.orEmpty().lowercase().contains(query) ||
                item.entity.note.orEmpty().lowercase().contains(query) ||
                item.category?.name.orEmpty().lowercase().contains(query) ||
                item.account?.name.orEmpty().lowercase().contains(query)
            matchesAccount && matchesType && matchesQuery
        }

        val grouped = visibleItems.groupBy {
            Instant.ofEpochMilli(it.entity.timestamp).atZone(zone).toLocalDate()
        }.toSortedMap(compareByDescending { it })

        val dayExpenses = grouped.mapValues { (_, list) ->
            list.filter { it.entity.type == TransactionType.EXPENSE.name }
                .fold(BigDecimal.ZERO) { acc, it -> acc.add(it.converted.get(bundle.prefs.displayCurrency)) }
        }

        val dayTargetType = activeTypeFilter ?: TransactionType.EXPENSE
        val dayFiltered = grouped.mapValues { (_, list) ->
            list.filter { it.entity.type == dayTargetType.name }
                .fold(BigDecimal.ZERO) { acc, it -> acc.add(it.converted.get(bundle.prefs.displayCurrency)) }
        }

        val seenPairs = mutableSetOf<String>()
        val suggestions = mutableListOf<TransferSuggestionUi>()
        for (tx in bundle.transactions) {
            val pairedId = tx.suggestedLinkTransactionId ?: continue
            if (tx.linkedTransactionId != null) continue
            val paired = txsById[pairedId] ?: continue
            val key = listOf(tx.id, paired.id).sorted().joinToString("|")
            if (seenPairs.add(key)) {
                suggestions += TransferSuggestionUi(
                    primary = tx,
                    paired = paired,
                    primaryAccountName = accountsById[tx.accountId]?.name ?: tx.accountId,
                    pairedAccountName = accountsById[paired.accountId]?.name ?: paired.accountId
                )
            }
        }

        val vndRate = bundle.rates["VND"]
        val rubRate = bundle.rates["RUB"]
        val nowMs = System.currentTimeMillis()
        val ratesAreApproximate = vndRate == null || rubRate == null ||
            vndRate.source.equals("SEED", ignoreCase = true) ||
            rubRate.source.equals("SEED", ignoreCase = true) ||
            (nowMs - minOf(vndRate.updatedAt, rubRate.updatedAt) > 24 * 60 * 60_000L)

        FeedUiState(
            selectedMonth = month,
            displayCurrency = bundle.prefs.displayCurrency,
            rateMode = bundle.prefs.rateMode,
            heroMetric = metric,
            searchOpen = filter.open,
            searchQuery = filter.query,
            filterAccountId = filter.accountId,
            filterType = activeTypeFilter,
            monthlyIncome = income,
            monthlyExpense = expense,
            usdtToVnd = vndRate?.unitsPerUsdt ?: BigDecimal("26300"),
            usdtToRub = rubRate?.unitsPerUsdt ?: BigDecimal("83.5"),
            vndSource = vndRate?.source ?: "SEED",
            rubSource = rubRate?.source ?: "SEED",
            ratesAreApproximate = ratesAreApproximate,
            ratesMap = bundle.rates,
            isRefreshingRates = refreshing,
            statusMessage = message,
            trackedAccounts = bundle.accounts.filter { it.trackBalance && it.isEnabled },
            allAccounts = bundle.accounts,
            allCategories = bundle.categories,
            counterparties = bundle.counterparties,
            groupedTransactions = grouped,
            dayExpenseTotals = dayExpenses,
            dayFilteredTotals = dayFiltered,
            transferSuggestions = suggestions,
            pendingRuleSuggestion = suggestion
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FeedUiState()
    )

    fun previousMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
    }

    fun setDisplayCurrency(currency: DisplayCurrency) {
        viewModelScope.launch { prefsRepo.setDisplayCurrency(currency) }
    }

    fun setHeroMetric(metric: HeroMetric) {
        heroMetric.value = metric
    }

    fun toggleSearch() {
        val current = searchState.value
        searchState.value = if (current.open) {
            SearchFilterState()
        } else {
            current.copy(open = true)
        }
    }

    fun setSearchQuery(query: String) {
        searchState.value = searchState.value.copy(query = query)
    }

    fun setFilterAccount(accountId: String?) {
        searchState.value = searchState.value.copy(accountId = accountId)
    }

    fun setFilterType(type: TransactionType?) {
        viewModelScope.launch { prefsRepo.setFeedTypeFilter(type) }
    }

    fun loadEditorTransactions() {
        viewModelScope.launch(Dispatchers.IO) {
            _editorTransactions.value = repository.getActiveTransactions()
        }
    }

    fun refreshRates() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            val result = exchangeRateRepository.refreshAllRates()
            statusMessage.value = if (result.errors.isEmpty()) {
                "Курсы обновлены (${result.vndSourceUsed} / ${result.rubSourceUsed})"
            } else {
                "Обновлено частично: ${result.errors.joinToString("; ")}"
            }
            isRefreshing.value = false
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun saveTransaction(
        existingId: String?,
        type: TransactionType,
        amount: BigDecimal,
        currency: String,
        accountId: String,
        categoryId: String,
        note: String?,
        merchant: String?,
        timestamp: Long,
        rawNotificationId: String?,
        autoRulePattern: String?
    ) {
        viewModelScope.launch {
            val before = existingId?.let { repository.getTransactionById(it) }
            val cleanMerchant = merchant?.trim()?.takeIf { it.isNotEmpty() }

            repository.saveTransaction(
                existingId = existingId,
                type = type,
                amount = amount,
                currency = currency,
                accountId = accountId,
                categoryId = categoryId,
                note = note,
                merchant = cleanMerchant,
                timestamp = timestamp,
                rawNotificationId = rawNotificationId,
                createAutoRulePattern = autoRulePattern
            )

            if (before != null) {
                val changedMerchant = cleanMerchant != null && cleanMerchant != before.merchant
                val changedCategory = categoryId != before.categoryId && categoryId != DefaultIds.CAT_UNCATEGORIZED
                val changedType = type.name != before.type

                if (changedMerchant || changedCategory || changedType) {
                    val account = uiState.value.allAccounts.firstOrNull { it.id == accountId }
                    val cpAccount = before.counterpartyAccount
                        ?: MerchantCleaner.extractCounterpartyAccount(before.note, before.merchant, account?.accountNumber)
                    val keyword = MerchantCleaner.suggestMatchKeyword(before.merchant, before.note, account?.name)

                    if (cpAccount != null || keyword != null) {
                        val allTxs = repository.getActiveTransactions()
                        cachedSuggestionTxs = allTxs
                        val useAccount = cpAccount != null
                        val newMerchant = if (changedMerchant) cleanMerchant else null
                        val newCategoryId = if (changedCategory) categoryId else null
                        val newType = if (changedType) type else null
                        val matches = computeSuggestionMatches(
                            editedTxId = before.id,
                            counterpartyAccount = cpAccount,
                            keyword = keyword,
                            useAccountMatch = useAccount,
                            newMerchant = newMerchant,
                            newCategoryId = newCategoryId,
                            newType = newType,
                            transactions = allTxs
                        )
                        pendingRuleSuggestion.value = PostEditRuleSuggestion(
                            editedTxId = before.id,
                            sourceAccountId = accountId,
                            counterpartyAccount = cpAccount,
                            suggestedKeyword = keyword,
                            useAccountMatch = useAccount,
                            newMerchant = newMerchant,
                            newCategoryId = newCategoryId,
                            newType = newType,
                            matchingPast = matches
                        )
                    }
                }
            } else if (autoRulePattern != null) {
                statusMessage.value = "Операция сохранена и создано автоправило «$autoRulePattern»"
            }
        }
    }

    fun updateRuleSuggestionCondition(useAccountMatch: Boolean, keyword: String) {
        val current = pendingRuleSuggestion.value ?: return
        val effectiveUseAccount = useAccountMatch && !current.counterpartyAccount.isNullOrBlank()
        val matches = computeSuggestionMatches(
            editedTxId = current.editedTxId,
            counterpartyAccount = current.counterpartyAccount,
            keyword = keyword.trim().ifEmpty { null },
            useAccountMatch = effectiveUseAccount,
            newMerchant = current.newMerchant,
            newCategoryId = current.newCategoryId,
            newType = current.newType,
            transactions = cachedSuggestionTxs
        )
        pendingRuleSuggestion.value = current.copy(
            useAccountMatch = effectiveUseAccount,
            suggestedKeyword = keyword,
            matchingPast = matches
        )
    }

    fun dismissRuleSuggestion() {
        pendingRuleSuggestion.value = null
        cachedSuggestionTxs = emptyList()
    }

    fun confirmRuleSuggestion(applyToPast: Boolean) {
        val s = pendingRuleSuggestion.value ?: return
        pendingRuleSuggestion.value = null
        val txsToApply = if (applyToPast) s.matchingPast else emptyList()
        cachedSuggestionTxs = emptyList()

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (s.useAccountMatch && !s.counterpartyAccount.isNullOrBlank()) {
                val normAcc = MerchantCleaner.normalizeAccountNumber(s.counterpartyAccount)
                val existingCp = normAcc?.let { acc ->
                    uiState.value.counterparties.firstOrNull {
                        MerchantCleaner.normalizeAccountNumber(it.accountNumber) == acc
                    }
                }
                val displayName = s.newMerchant
                    ?: existingCp?.displayName
                    ?: s.suggestedKeyword?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Счёт …${s.counterpartyAccount.takeLast(4)}"
                repository.upsertCounterparty(
                    CounterpartyEntity(
                        id = existingCp?.id ?: UuidGenerator.newId(now),
                        displayName = displayName,
                        accountNumber = s.counterpartyAccount,
                        matchKeyword = existingCp?.matchKeyword,
                        defaultCategoryId = s.newCategoryId ?: existingCp?.defaultCategoryId,
                        defaultType = s.newType?.name ?: existingCp?.defaultType,
                        note = existingCp?.note,
                        createdAt = existingCp?.createdAt ?: now,
                        updatedAt = now
                    )
                )
            } else {
                val kw = s.suggestedKeyword?.trim()?.takeIf { it.length >= 2 } ?: return@launch
                val draft = TransactionRuleEntity(
                    id = UuidGenerator.newId(now),
                    name = "",
                    textContains = kw,
                    setMerchant = s.newMerchant,
                    setCategoryId = s.newCategoryId,
                    setType = s.newType?.name,
                    priority = 30,
                    isEnabled = true,
                    createdAt = now,
                    updatedAt = now
                )
                val autoName = TransactionRuleEngine.generateRuleName(
                    rule = draft,
                    accountsById = uiState.value.allAccounts.associateBy { it.id },
                    categoriesById = uiState.value.allCategories.associateBy { it.id }
                )
                repository.upsertTransactionRule(draft.copy(name = autoName))
            }

            val updatedCount = if (txsToApply.isNotEmpty()) {
                repository.applyRetroactiveMatches(txsToApply)
            } else {
                0
            }
            statusMessage.value = if (updatedCount > 0) {
                "Правило сохранено, обновлено операций: $updatedCount"
            } else {
                "Правило сохранено для будущих пушей"
            }
        }
    }

    fun saveCounterpartyFromEditor(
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
            val updatedCount = if (applyToPast && matches.isNotEmpty()) {
                repository.applyRetroactiveMatches(matches)
            } else {
                0
            }
            _editorTransactions.value = repository.getActiveTransactions()
            statusMessage.value = if (updatedCount > 0) {
                "Контрагент «$displayName» сохранён, обновлено операций: $updatedCount"
            } else {
                "Контрагент «$displayName» сохранён"
            }
        }
    }

    private fun computeSuggestionMatches(
        editedTxId: String,
        counterpartyAccount: String?,
        keyword: String?,
        useAccountMatch: Boolean,
        newMerchant: String?,
        newCategoryId: String?,
        newType: TransactionType?,
        transactions: List<TransactionEntity>
    ): List<RetroactiveMatch> {
        val now = System.currentTimeMillis()
        return if (useAccountMatch && !counterpartyAccount.isNullOrBlank()) {
            val draftCp = CounterpartyEntity(
                id = "draft",
                displayName = newMerchant.orEmpty(),
                accountNumber = counterpartyAccount,
                defaultCategoryId = newCategoryId,
                defaultType = newType?.name,
                createdAt = now,
                updatedAt = now
            )
            TransactionRuleEngine.findRetroactiveMatchesForCounterparty(draftCp, transactions, excludeTxId = editedTxId)
        } else if (!keyword.isNullOrBlank() && keyword.trim().length >= 2) {
            val draftRule = TransactionRuleEntity(
                id = "draft",
                name = "draft",
                textContains = keyword.trim(),
                setMerchant = newMerchant,
                setCategoryId = newCategoryId,
                setType = newType?.name,
                createdAt = now,
                updatedAt = now
            )
            TransactionRuleEngine.findRetroactiveMatchesForRule(draftRule, transactions, excludeTxId = editedTxId)
        } else {
            emptyList()
        }
    }

    fun deleteTransaction(id: String) {
        viewModelScope.launch {
            repository.deleteTransaction(id)
            statusMessage.value = "Операция удалена"
        }
    }

    fun updateAccountBalance(accountId: String, newBalance: BigDecimal) {
        viewModelScope.launch {
            repository.updateAccountBalance(accountId, newBalance)
        }
    }

    fun confirmTransferLink(txIdA: String, txIdB: String) {
        viewModelScope.launch {
            repository.confirmTransferLink(txIdA, txIdB)
            statusMessage.value = "Склеено как перевод / P2P"
        }
    }

    fun dismissTransferSuggestion(txIdA: String, txIdB: String) {
        viewModelScope.launch {
            repository.dismissTransferSuggestion(txIdA, txIdB)
        }
    }
}
