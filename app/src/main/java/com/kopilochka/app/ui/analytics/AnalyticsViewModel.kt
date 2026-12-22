package com.kopilochka.app.ui.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.preferences.UserPreferences
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.RateCalculationMode
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.ui.components.DonutSlice
import com.kopilochka.app.ui.components.StackedBarBucket
import com.kopilochka.app.ui.components.StackedBarSegment
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

enum class AnalyticsChartMode {
    DONUT,
    BARS
}

enum class BarGranularity(val labelRu: String) {
    DAY("Дни"),
    WEEK("Недели")
}

data class BreakdownRow(
    val id: String,
    val label: String,
    val iconKey: String,
    val colorHex: Long,
    val amount: BigDecimal,
    val percent: Float,
    val count: Int,
    val secondaryAmount: BigDecimal
)

data class DrillDownTransactionUi(
    val tx: TransactionEntity,
    val accountName: String,
    val convertedAmount: BigDecimal
)

data class AnalyticsUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val availableMonths: List<YearMonth> = emptyList(),
    val selectedAccountId: String? = null,
    val allAccounts: List<AccountEntity> = emptyList(),
    val displayCurrency: DisplayCurrency = DisplayCurrency.VND,
    val secondaryCurrency: DisplayCurrency = DisplayCurrency.USD,
    val rateMode: RateCalculationMode = RateCalculationMode.AT_TRANSACTION_TIME,
    val chartMode: AnalyticsChartMode = AnalyticsChartMode.DONUT,
    val barGranularity: BarGranularity = BarGranularity.DAY,
    val showExpenses: Boolean = true,
    val groupByAccount: Boolean = false,
    val totalAmount: BigDecimal = BigDecimal.ZERO,
    val listTotalAmount: BigDecimal = BigDecimal.ZERO,
    val avgPerDay: BigDecimal = BigDecimal.ZERO,
    val deltaVsPrevMonthPct: Int? = null,
    val prevMonthShort: String = "",
    val selectedSliceId: String? = null,
    val selectedBarKey: String? = null,
    val selectedBarLabel: String? = null,
    val donutSlices: List<DonutSlice> = emptyList(),
    val barBuckets: List<StackedBarBucket> = emptyList(),
    val breakdownRows: List<BreakdownRow> = emptyList(),
    val drillDownTitle: String? = null,
    val drillDownColorHex: Long = 0xFF10B981L,
    val drillDownIconKey: String = "category",
    val drillDownTotal: BigDecimal = BigDecimal.ZERO,
    val drillDownTransactions: List<DrillDownTransactionUi> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    private val repository: KopilochkaRepository,
    private val prefsRepo: UserPreferencesRepository
) : ViewModel() {

    private data class ControlsState(
        val selectedMonth: YearMonth = YearMonth.now(),
        val selectedAccountId: String? = null,
        val chartMode: AnalyticsChartMode = AnalyticsChartMode.DONUT,
        val barGranularity: BarGranularity = BarGranularity.DAY,
        val showExpenses: Boolean = true,
        val groupByAccount: Boolean = false,
        val selectedSliceId: String? = null,
        val selectedBarKey: String? = null,
        val drillDownId: String? = null
    )

    private data class DataBundle(
        val transactions: List<TransactionEntity>,
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val rates: Map<String, ExchangeRateEntity>,
        val prefs: UserPreferences
    )

    private val controls = MutableStateFlow(ControlsState())
    private val ruLocale = Locale("ru", "RU")

    private val rangeTransactionsFlow = controls
        .map { it.selectedMonth }
        .distinctUntilChanged()
        .flatMapLatest { month ->
            val zone = ZoneId.systemDefault()
            val startMs = month.minusMonths(1).atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = month.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
            repository.observeTransactionsBetween(startMs, endMs)
        }

    private val bundleFlow = combine(
        rangeTransactionsFlow,
        repository.observeAccounts(),
        repository.observeCategories(),
        repository.observeRates(),
        prefsRepo.preferences
    ) { txs, accounts, categories, rates, prefs ->
        DataBundle(txs, accounts, categories, rates.associateBy { it.currencyCode.uppercase() }, prefs)
    }

    val uiState: StateFlow<AnalyticsUiState> = combine(bundleFlow, controls) { bundle, ctrl ->
        val zone = ZoneId.systemDefault()
        val nowMonth = YearMonth.now(zone)
        val months = (5 downTo 0).map { nowMonth.minusMonths(it.toLong()) }
        val targetType = if (ctrl.showExpenses) TransactionType.EXPENSE.name else TransactionType.INCOME.name
        val displayCur = bundle.prefs.displayCurrency
        val secondaryCur = if (displayCur == DisplayCurrency.VND) DisplayCurrency.USD else DisplayCurrency.VND

        val accountsById = bundle.accounts.associateBy { it.id }
        val categoriesById = bundle.categories.associateBy { it.id }

        val baseTxs = bundle.transactions.filter { tx ->
            tx.type == targetType && (ctrl.selectedAccountId == null || tx.accountId == ctrl.selectedAccountId)
        }

        val monthTxs = baseTxs.filter {
            YearMonth.from(Instant.ofEpochMilli(it.timestamp).atZone(zone)) == ctrl.selectedMonth
        }
        val prevMonth = ctrl.selectedMonth.minusMonths(1)
        val prevTxs = baseTxs.filter {
            YearMonth.from(Instant.ofEpochMilli(it.timestamp).atZone(zone)) == prevMonth
        }

        val convertedMonth = monthTxs.map { tx ->
            val conv = CurrencyConverter.convertTransaction(tx, bundle.prefs.rateMode, bundle.rates)
            Triple(tx, conv.get(displayCur), conv.get(secondaryCur))
        }
        val monthTotal = convertedMonth.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.second) }
        val prevTotal = prevTxs.fold(BigDecimal.ZERO) { acc, tx ->
            acc.add(CurrencyConverter.convertTransaction(tx, bundle.prefs.rateMode, bundle.rates).get(displayCur))
        }

        val deltaPct = if (prevTotal > BigDecimal.ZERO) {
            monthTotal.subtract(prevTotal)
                .multiply(BigDecimal(100))
                .divide(prevTotal, 0, RoundingMode.HALF_UP)
                .toInt()
        } else null

        val daysElapsed = if (ctrl.selectedMonth == nowMonth) {
            LocalDate.now(zone).dayOfMonth.coerceAtLeast(1)
        } else {
            ctrl.selectedMonth.lengthOfMonth()
        }
        val avgPerDay = monthTotal.divide(BigDecimal(daysElapsed), 2, RoundingMode.HALF_UP)

        fun groupId(tx: TransactionEntity): String = if (ctrl.groupByAccount) tx.accountId else tx.categoryId
        fun groupColor(id: String): Long = if (ctrl.groupByAccount) {
            when (accountsById[id]?.sourceType) {
                "BANK" -> 0xFF0F766EL
                "EXCHANGE" -> 0xFFF59E0BL
                else -> 0xFF10B981L
            }
        } else {
            categoriesById[id]?.colorHex ?: 0xFF64748BL
        }
        fun groupLabel(id: String): String = if (ctrl.groupByAccount) {
            accountsById[id]?.name ?: id
        } else {
            categoriesById[id]?.name ?: "Без категории"
        }
        fun groupIcon(id: String): String = if (ctrl.groupByAccount) {
            if (accountsById[id]?.sourceType == "BANK") "bank" else "wallet"
        } else {
            categoriesById[id]?.iconKey ?: "help"
        }

        // Stacked Bar Buckets
        val monthShort = ctrl.selectedMonth.month.getDisplayName(java.time.format.TextStyle.SHORT, ruLocale)
        val buckets: List<StackedBarBucket> = when (ctrl.barGranularity) {
            BarGranularity.DAY -> {
                val byDay = convertedMonth.groupBy {
                    Instant.ofEpochMilli(it.first.timestamp).atZone(zone).dayOfMonth
                }
                val maxDay = byDay.keys.maxOrNull() ?: ctrl.selectedMonth.lengthOfMonth().coerceAtMost(14)
                val minPresent = byDay.keys.minOrNull() ?: maxDay
                val startDay = maxOf(1, minOf(minPresent, maxDay - 6).coerceAtLeast(maxDay - 13))
                (startDay..maxDay).map { day ->
                    val items = byDay[day].orEmpty()
                    val segs = items.groupBy { groupId(it.first) }.map { (gid, list) ->
                        StackedBarSegment(
                            id = gid,
                            colorHex = groupColor(gid),
                            amount = list.fold(BigDecimal.ZERO) { acc, it -> acc.add(it.second) }
                        )
                    }
                    val total = segs.fold(BigDecimal.ZERO) { acc, s -> acc.add(s.amount) }
                    StackedBarBucket(
                        key = "d-$day",
                        shortLabel = day.toString(),
                        fullLabel = "$day $monthShort",
                        total = total,
                        segments = segs
                    )
                }
            }
            BarGranularity.WEEK -> {
                (1..5).map { weekIdx ->
                    val items = convertedMonth.filter {
                        val day = Instant.ofEpochMilli(it.first.timestamp).atZone(zone).dayOfMonth
                        ((day - 1) / 7 + 1).coerceAtMost(5) == weekIdx
                    }
                    val segs = items.groupBy { groupId(it.first) }.map { (gid, list) ->
                        StackedBarSegment(
                            id = gid,
                            colorHex = groupColor(gid),
                            amount = list.fold(BigDecimal.ZERO) { acc, it -> acc.add(it.second) }
                        )
                    }
                    val total = segs.fold(BigDecimal.ZERO) { acc, s -> acc.add(s.amount) }
                    StackedBarBucket(
                        key = "w-$weekIdx",
                        shortLabel = "Н$weekIdx",
                        fullLabel = "Неделя $weekIdx · $monthShort",
                        total = total,
                        segments = segs
                    )
                }
            }
        }

        // Filter list when a stacked bar day/week is selected
        val activeBarKey = if (ctrl.chartMode == AnalyticsChartMode.BARS) ctrl.selectedBarKey else null
        val listItems = if (activeBarKey == null) {
            convertedMonth
        } else {
            convertedMonth.filter { (tx, _, _) ->
                val day = Instant.ofEpochMilli(tx.timestamp).atZone(zone).dayOfMonth
                if (ctrl.barGranularity == BarGranularity.DAY) {
                    "d-$day" == activeBarKey
                } else {
                    "w-${((day - 1) / 7 + 1).coerceAtMost(5)}" == activeBarKey
                }
            }
        }
        val listTotal = listItems.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.second) }

        val breakdownRows = listItems.groupBy { groupId(it.first) }.map { (id, items) ->
            val sum = items.fold(BigDecimal.ZERO) { acc, it -> acc.add(it.second) }
            val secSum = items.fold(BigDecimal.ZERO) { acc, it -> acc.add(it.third) }
            val pct = if (listTotal > BigDecimal.ZERO) {
                sum.divide(listTotal, 4, RoundingMode.HALF_UP).toFloat()
            } else 0f
            BreakdownRow(
                id = id,
                label = groupLabel(id),
                iconKey = groupIcon(id),
                colorHex = groupColor(id),
                amount = sum,
                percent = pct,
                count = items.size,
                secondaryAmount = secSum
            )
        }.sortedByDescending { it.amount }

        val slices = breakdownRows.map {
            DonutSlice(it.id, it.label, it.colorHex, it.amount, it.percent)
        }

        val drillId = ctrl.drillDownId
        val drillRow = drillId?.let { id -> breakdownRows.firstOrNull { it.id == id } }
        val drillTxs = if (drillId != null) {
            listItems
                .filter { groupId(it.first) == drillId }
                .sortedByDescending { it.first.timestamp }
                .map { (tx, amt, _) ->
                    DrillDownTransactionUi(
                        tx = tx,
                        accountName = accountsById[tx.accountId]?.name ?: tx.accountId,
                        convertedAmount = amt
                    )
                }
        } else emptyList()

        val prevShort = prevMonth.month.getDisplayName(java.time.format.TextStyle.SHORT, ruLocale)
        val barLabel = activeBarKey?.let { key -> buckets.firstOrNull { it.key == key }?.fullLabel }

        AnalyticsUiState(
            selectedMonth = ctrl.selectedMonth,
            availableMonths = months,
            selectedAccountId = ctrl.selectedAccountId,
            allAccounts = bundle.accounts,
            displayCurrency = displayCur,
            secondaryCurrency = secondaryCur,
            rateMode = bundle.prefs.rateMode,
            chartMode = ctrl.chartMode,
            barGranularity = ctrl.barGranularity,
            showExpenses = ctrl.showExpenses,
            groupByAccount = ctrl.groupByAccount,
            totalAmount = monthTotal,
            listTotalAmount = listTotal,
            avgPerDay = avgPerDay,
            deltaVsPrevMonthPct = deltaPct,
            prevMonthShort = prevShort,
            selectedSliceId = ctrl.selectedSliceId,
            selectedBarKey = activeBarKey,
            selectedBarLabel = barLabel,
            donutSlices = slices,
            barBuckets = buckets,
            breakdownRows = breakdownRows,
            drillDownTitle = drillRow?.label,
            drillDownColorHex = drillRow?.colorHex ?: 0xFF10B981L,
            drillDownIconKey = drillRow?.iconKey ?: "category",
            drillDownTotal = drillRow?.amount ?: BigDecimal.ZERO,
            drillDownTransactions = drillTxs
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsUiState()
    )

    fun setMonth(month: YearMonth) {
        controls.value = controls.value.copy(
            selectedMonth = month,
            selectedSliceId = null,
            selectedBarKey = null,
            drillDownId = null
        )
    }

    fun setAccount(accountId: String?) {
        controls.value = controls.value.copy(
            selectedAccountId = accountId,
            selectedSliceId = null,
            selectedBarKey = null,
            drillDownId = null
        )
    }

    fun setChartMode(mode: AnalyticsChartMode) {
        controls.value = controls.value.copy(
            chartMode = mode,
            selectedSliceId = null,
            selectedBarKey = null
        )
    }

    fun setBarGranularity(granularity: BarGranularity) {
        controls.value = controls.value.copy(
            barGranularity = granularity,
            selectedBarKey = null
        )
    }

    fun setShowExpenses(expenses: Boolean) {
        controls.value = controls.value.copy(
            showExpenses = expenses,
            selectedSliceId = null,
            selectedBarKey = null,
            drillDownId = null
        )
    }

    fun setGroupByAccount(byAccount: Boolean) {
        controls.value = controls.value.copy(
            groupByAccount = byAccount,
            selectedSliceId = null,
            drillDownId = null
        )
    }

    fun setSelectedSlice(id: String?) {
        controls.value = controls.value.copy(selectedSliceId = id)
    }

    fun setSelectedBar(key: String?) {
        controls.value = controls.value.copy(selectedBarKey = key)
    }

    fun openDrillDown(id: String) {
        controls.value = controls.value.copy(drillDownId = id)
    }

    fun closeDrillDown() {
        controls.value = controls.value.copy(drillDownId = null)
    }

    fun setDisplayCurrency(currency: DisplayCurrency) {
        viewModelScope.launch { prefsRepo.setDisplayCurrency(currency) }
    }

    fun setRateMode(mode: RateCalculationMode) {
        viewModelScope.launch { prefsRepo.setRateMode(mode) }
    }
}
