package com.kopilochka.app.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.preferences.UserPreferences
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.data.repository.ExchangeRateRepository
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.domain.currency.ConvertedAmounts
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.RateCalculationMode
import com.kopilochka.app.domain.model.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    val ratesMap: Map<String, ExchangeRateEntity> = emptyMap(),
    val isRefreshingRates: Boolean = false,
    val statusMessage: String? = null,
    val trackedAccounts: List<AccountEntity> = emptyList(),
    val allAccounts: List<AccountEntity> = emptyList(),
    val allCategories: List<CategoryEntity> = emptyList(),
    val groupedTransactions: Map<LocalDate, List<TransactionUiItem>> = emptyMap(),
    val dayExpenseTotals: Map<LocalDate, BigDecimal> = emptyMap(),
    val transferSuggestions: List<TransferSuggestionUi> = emptyList()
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

    private data class SearchFilterState(
        val open: Boolean = false,
        val query: String = "",
        val accountId: String? = null,
        val type: TransactionType? = null
    )

    private data class FeedDataBundle(
        val transactions: List<TransactionEntity>,
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val rates: Map<String, ExchangeRateEntity>,
        val prefs: UserPreferences
    )

    private val monthTransactionsFlow = selectedMonth.flatMapLatest { month ->
        val zone = ZoneId.systemDefault()
        val startMs = month.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = month.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        repository.observeTransactionsBetween(startMs, endMs)
    }

    private val dataFlow = combine(
        monthTransactionsFlow,
        repository.observeAccounts(),
        repository.observeCategories(),
        repository.observeRates(),
        prefsRepo.preferences
    ) { txs, accounts, categories, rates, prefs ->
        FeedDataBundle(txs, accounts, categories, rates.associateBy { it.currencyCode.uppercase() }, prefs)
    }

    val uiState: StateFlow<FeedUiState> = combine(
        dataFlow,
        selectedMonth,
        heroMetric,
        searchState,
        combine(isRefreshing, statusMessage) { r, m -> r to m }
    ) { bundle, month, metric, filter, (refreshing, message) ->
        val zone = ZoneId.systemDefault()
        val accountsById = bundle.accounts.associateBy { it.id }
        val categoriesById = bundle.categories.associateBy { it.id }
        val txsById = bundle.transactions.associateBy { it.id }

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
            val matchesType = filter.type == null || item.entity.type == filter.type.name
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

        FeedUiState(
            selectedMonth = month,
            displayCurrency = bundle.prefs.displayCurrency,
            rateMode = bundle.prefs.rateMode,
            heroMetric = metric,
            searchOpen = filter.open,
            searchQuery = filter.query,
            filterAccountId = filter.accountId,
            filterType = filter.type,
            monthlyIncome = income,
            monthlyExpense = expense,
            usdtToVnd = vndRate?.unitsPerUsdt ?: BigDecimal("26300"),
            usdtToRub = rubRate?.unitsPerUsdt ?: BigDecimal("83.5"),
            vndSource = vndRate?.source ?: "SEED",
            rubSource = rubRate?.source ?: "SEED",
            ratesMap = bundle.rates,
            isRefreshingRates = refreshing,
            statusMessage = message,
            trackedAccounts = bundle.accounts.filter { it.trackBalance && it.isEnabled },
            allAccounts = bundle.accounts,
            allCategories = bundle.categories,
            groupedTransactions = grouped,
            dayExpenseTotals = dayExpenses,
            transferSuggestions = suggestions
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
        searchState.value = searchState.value.copy(type = type)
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
            repository.saveTransaction(
                existingId = existingId,
                type = type,
                amount = amount,
                currency = currency,
                accountId = accountId,
                categoryId = categoryId,
                note = note,
                merchant = merchant,
                timestamp = timestamp,
                rawNotificationId = rawNotificationId,
                createAutoRulePattern = autoRulePattern
            )
            if (autoRulePattern != null) {
                statusMessage.value = "Операция сохранена и создано автоправило «$autoRulePattern»"
            }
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
