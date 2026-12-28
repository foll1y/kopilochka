package com.kopilochka.app.ui.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.RateCalculationMode
import com.kopilochka.app.ui.components.CategoryIcons
import com.kopilochka.app.ui.components.DateFormatters
import com.kopilochka.app.ui.components.DropdownOption
import com.kopilochka.app.ui.components.InteractiveDonutChart
import com.kopilochka.app.ui.components.InteractiveStackedBarChart
import com.kopilochka.app.ui.components.KopilochkaDropdownPill
import com.kopilochka.app.ui.theme.KopilochkaTheme
import com.kopilochka.app.ui.theme.TabularStyle
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    viewModel: AnalyticsViewModel = hiltViewModel()
) {
    val c = KopilochkaTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ruLocale = remember { Locale("ru", "RU") }

    val accountOptions = remember(state.allAccounts) {
        buildList<DropdownOption<String?>> {
            add(DropdownOption(null, "Все счета", "Банк, наличные и биржи"))
            state.allAccounts.forEach { acc ->
                val sub = if (acc.trackBalance) {
                    "Баланс: ${CurrencyConverter.formatAmount(acc.currentBalance, acc.defaultCurrency)}"
                } else {
                    "${acc.sourceType} · ${acc.defaultCurrency}"
                }
                add(DropdownOption(acc.id, acc.name, sub))
            }
        }
    }
    val selectedAccountLabel = state.allAccounts.firstOrNull { it.id == state.selectedAccountId }?.name ?: "Все счета"

    val rateOptions = remember {
        listOf(
            DropdownOption(RateCalculationMode.AT_TRANSACTION_TIME, "По курсу на дату", "Фиксированный снимок"),
            DropdownOption(RateCalculationMode.CURRENT, "По текущему курсу", "Живой курс USDT")
        )
    }
    val currencyOptions = remember {
        DisplayCurrency.entries.map {
            val name = when (it) {
                DisplayCurrency.VND -> "Вьетнамский донг"
                DisplayCurrency.USD -> "Доллар США"
                DisplayCurrency.RUB -> "Российский рубль"
            }
            DropdownOption(it, "${it.symbol}  ${it.code}", name)
        }
    }
    val flowOptions = remember {
        listOf(
            DropdownOption(true, "Расходы", "Все траты без P2P"),
            DropdownOption(false, "Доходы", "Депозиты и переводы")
        )
    }
    val groupOptions = remember {
        listOf(
            DropdownOption(false, "По категориям", "Еда, жильё, Grab..."),
            DropdownOption(true, "По счетам", "VietinBank, Binance...")
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
    ) {
        // Compact 2-row header with 5 real DropdownMenus
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                KopilochkaDropdownPill(
                    label = selectedAccountLabel,
                    options = accountOptions,
                    selected = state.selectedAccountId,
                    onSelect = viewModel::setAccount,
                    leadingIcon = Icons.Default.AccountBalanceWallet,
                    borderless = true
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KopilochkaDropdownPill(
                        label = if (state.rateMode == RateCalculationMode.AT_TRANSACTION_TIME) "На дату" else "Текущий",
                        options = rateOptions,
                        selected = state.rateMode,
                        onSelect = viewModel::setRateMode,
                        compact = true
                    )
                    KopilochkaDropdownPill(
                        label = state.displayCurrency.symbol,
                        options = currencyOptions,
                        selected = state.displayCurrency,
                        onSelect = viewModel::setDisplayCurrency,
                        compact = true
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Donut / Bars compact icon toggle
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val donutActive = state.chartMode == AnalyticsChartMode.DONUT
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 28.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (donutActive) c.accent else Color.Transparent)
                            .clickable { viewModel.setChartMode(AnalyticsChartMode.DONUT) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.DonutLarge,
                            contentDescription = "Кольцевая диаграмма",
                            tint = if (donutActive) c.onAccent else c.muted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 28.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (!donutActive) c.accent else Color.Transparent)
                            .clickable { viewModel.setChartMode(AnalyticsChartMode.BARS) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.BarChart,
                            contentDescription = "Столбчатая диаграмма",
                            tint = if (!donutActive) c.onAccent else c.muted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KopilochkaDropdownPill(
                        label = if (state.showExpenses) "Расходы" else "Доходы",
                        options = flowOptions,
                        selected = state.showExpenses,
                        onSelect = viewModel::setShowExpenses,
                        compact = true
                    )
                    KopilochkaDropdownPill(
                        label = if (state.groupByAccount) "Счета" else "Категории",
                        options = groupOptions,
                        selected = state.groupByAccount,
                        onSelect = viewModel::setGroupByAccount,
                        compact = true
                    )
                }
            }
        }

        // Horizontal scrollable month strip with accent underline
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            state.availableMonths.forEach { month ->
                val active = month == state.selectedMonth
                val label = month.month.getDisplayName(TextStyle.FULL_STANDALONE, ruLocale)
                    .replaceFirstChar { it.titlecase(ruLocale) }
                Column(
                    modifier = Modifier
                        .clickable { viewModel.setMonth(month) }
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) c.text else c.muted,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .height(2.5.dp)
                            .width(42.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) c.accent else Color.Transparent)
                    )
                }
            }
        }
        HorizontalDivider(color = c.divider, thickness = 0.8.dp)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Micro insight row: average/day + % delta vs previous month
            item(key = "insight") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "~${CurrencyConverter.formatDisplayCurrency(state.avgPerDay, state.displayCurrency)} / день",
                        style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                        color = c.muted
                    )
                    state.deltaVsPrevMonthPct?.let { delta ->
                        val positiveIsGood = if (state.showExpenses) delta <= 0 else delta >= 0
                        val badgeBg = if (positiveIsGood) c.accentSoft else c.expense.copy(alpha = 0.16f)
                        val badgeFg = if (positiveIsGood) c.income else c.expense
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(badgeBg)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${if (delta > 0) "+" else ""}$delta% к ${state.prevMonthShort}",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                fontWeight = FontWeight.SemiBold,
                                color = badgeFg
                            )
                        }
                    }
                }
            }

            // Chart Zone
            item(key = "chart") {
                if (state.chartMode == AnalyticsChartMode.DONUT) {
                    val selectedRow = state.breakdownRows.firstOrNull { it.id == state.selectedSliceId }
                    val secText = if (selectedRow != null) {
                        CurrencyConverter.formatDisplayCurrency(selectedRow.secondaryAmount, state.secondaryCurrency)
                    } else {
                        val totalSec = state.breakdownRows.fold(java.math.BigDecimal.ZERO) { acc, r ->
                            acc.add(r.secondaryAmount)
                        }
                        CurrencyConverter.formatDisplayCurrency(totalSec, state.secondaryCurrency)
                    }
                    InteractiveDonutChart(
                        slices = state.donutSlices,
                        totalAmount = state.listTotalAmount,
                        primaryCurrency = state.displayCurrency,
                        secondaryText = secText,
                        centerDefaultTitle = if (state.showExpenses) "Всего расходы" else "Всего доходы",
                        selectedSliceId = state.selectedSliceId,
                        onSelectSlice = viewModel::setSelectedSlice
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            BarGranularity.entries.forEach { gran ->
                                val active = state.barGranularity == gran
                                Column(
                                    modifier = Modifier
                                        .padding(start = 14.dp)
                                        .clickable { viewModel.setBarGranularity(gran) },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = gran.labelRu,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (active) c.text else c.muted,
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .height(2.dp)
                                            .width(28.dp)
                                            .background(if (active) c.accent else Color.Transparent)
                                    )
                                }
                            }
                        }

                        InteractiveStackedBarChart(
                            buckets = state.barBuckets,
                            primaryCurrency = state.displayCurrency,
                            selectedBarKey = state.selectedBarKey,
                            onSelectBar = viewModel::setSelectedBar
                        )
                    }
                }
            }

            // Selected bar filter chip
            state.selectedBarLabel?.let { barLabel ->
                item(key = "selected_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$barLabel  ·  ${CurrencyConverter.formatDisplayCurrency(state.listTotalAmount, state.displayCurrency)}",
                            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                            fontWeight = FontWeight.SemiBold,
                            color = c.text
                        )
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Сбросить фильтр дня",
                            tint = c.muted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { viewModel.setSelectedBar(null) }
                        )
                    }
                }
            }

            // Dedicated uncategorized highlight block
            if (!state.groupByAccount) {
                val uncatRow = state.breakdownRows.firstOrNull {
                    it.id == com.kopilochka.app.data.local.DefaultIds.CAT_UNCATEGORIZED
                }
                if (uncatRow != null) {
                    item(key = "uncategorized_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.warnSoft)
                                .border(1.dp, c.warnText.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .clickable { viewModel.openDrillDown(uncatRow.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Без категории · ${uncatRow.count} опер.",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.warnText
                                )
                                Text(
                                    text = "Нажмите, чтобы посмотреть список",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.muted
                                )
                            }
                            Text(
                                text = CurrencyConverter.formatDisplayCurrency(uncatRow.amount, state.displayCurrency),
                                style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                                fontWeight = FontWeight.SemiBold,
                                color = c.text
                            )
                        }
                    }
                }
            }

            // Flat breakdown list with 3dp colored share bar (no card bricks!)
            if (state.breakdownRows.isEmpty()) {
                item(key = "empty_rows") {
                    Text(
                        text = "Нет данных за выбранный отрезок",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                }
            } else {
                items(state.breakdownRows, key = { "row_${it.id}" }) { row ->
                    val highlighted = state.selectedSliceId == row.id
                    val barColor = Color(row.colorHex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (highlighted) c.surface else Color.Transparent)
                            .clickable { viewModel.openDrillDown(row.id) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(barColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = CategoryIcons.resolve(row.iconKey),
                                contentDescription = null,
                                tint = barColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Text(
                                    text = "${row.label} · ${row.count}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = c.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = CurrencyConverter.formatDisplayCurrency(row.amount, state.displayCurrency),
                                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.text
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(c.divider)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(row.percent.coerceIn(0.02f, 1f))
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(barColor)
                                    )
                                }
                                Text(
                                    text = "${(row.percent * 100).toInt()}% · ${CurrencyConverter.formatDisplayCurrency(row.secondaryAmount, state.secondaryCurrency)}",
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = c.muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Drill-down Bottom Sheet for category/account transactions
    if (state.drillDownTitle != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val tintColor = Color(state.drillDownColorHex)
        ModalBottomSheet(
            onDismissRequest = viewModel::closeDrillDown,
            sheetState = sheetState,
            containerColor = c.bg,
            dragHandle = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(tintColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = CategoryIcons.resolve(state.drillDownIconKey),
                                contentDescription = null,
                                tint = tintColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = state.drillDownTitle.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = c.text
                            )
                            Text(
                                text = "${state.drillDownTransactions.size} опер. · ${CurrencyConverter.formatDisplayCurrency(state.drillDownTotal, state.displayCurrency)}",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = c.muted
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c.surface)
                            .clickable(onClick = viewModel::closeDrillDown),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = c.muted, modifier = Modifier.size(18.dp))
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    itemsIndexed(state.drillDownTransactions, key = { _, it -> it.tx.id }) { idx, item ->
                        if (idx > 0) {
                            HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.tx.merchant?.takeIf { it.isNotBlank() }
                                        ?: item.tx.note?.takeIf { it.isNotBlank() }
                                        ?: item.accountName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = c.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${DateFormatters.formatDateTime(item.tx.timestamp)} · ${item.accountName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.muted
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = CurrencyConverter.formatAmount(item.tx.originalAmount, item.tx.originalCurrency),
                                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.text
                                )
                                Text(
                                    text = CurrencyConverter.formatDisplayCurrency(item.convertedAmount, state.displayCurrency),
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = c.muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
