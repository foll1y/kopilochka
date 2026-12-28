package com.kopilochka.app.ui.feed

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.parser.AmountParser
import com.kopilochka.app.ui.components.CategoryIcons
import com.kopilochka.app.ui.components.DateFormatters
import com.kopilochka.app.ui.components.DropdownOption
import com.kopilochka.app.ui.components.KopilochkaDropdownPill
import com.kopilochka.app.ui.components.LearnFromEditDialog
import com.kopilochka.app.ui.components.TransactionEditorInitial
import com.kopilochka.app.ui.components.TransactionEditorSheet
import com.kopilochka.app.ui.theme.KopilochkaTheme
import com.kopilochka.app.ui.theme.TabularStyle
import java.math.BigDecimal

@Composable
fun FeedScreen(
    viewModel: FeedViewModel = hiltViewModel()
) {
    val c = KopilochkaTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val editorTransactions by viewModel.editorTransactions.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var editorInitial by remember { mutableStateOf<TransactionEditorInitial?>(null) }
    var editingBalanceAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var showRatesAndAccounts by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val currencyOptions = remember {
        DisplayCurrency.entries.map {
            val subtitle = when (it) {
                DisplayCurrency.VND -> "Вьетнамский донг"
                DisplayCurrency.USD -> "Доллар США"
                DisplayCurrency.RUB -> "Российский рубль"
            }
            DropdownOption(it, "${it.symbol}  ${it.code}", subtitle)
        }
    }

    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.bg)
                .statusBarsPadding()
                .padding(bottom = padding.calculateBottomPadding())
        ) {
            // Minimal flat top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = viewModel::previousMonth, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Предыдущий месяц",
                            tint = c.muted
                        )
                    }
                    Text(
                        text = DateFormatters.formatMonthYear(state.selectedMonth),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text
                    )
                    IconButton(onClick = viewModel::nextMonth, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Следующий месяц",
                            tint = c.muted
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (state.searchOpen) c.accentSoft else Color.Transparent)
                            .clickable { viewModel.toggleSearch() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Поиск и фильтры",
                            tint = if (state.searchOpen) c.accent else c.muted,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    KopilochkaDropdownPill(
                        label = "${state.displayCurrency.symbol} ${state.displayCurrency.code}",
                        options = currencyOptions,
                        selected = state.displayCurrency,
                        onSelect = viewModel::setDisplayCurrency,
                        compact = true
                    )
                }
            }

            // Collapsible Search + Filter bar
            AnimatedVisibility(visible = state.searchOpen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::setSearchQuery,
                        placeholder = { Text("Поиск по названию, категории, счёту...", style = MaterialTheme.typography.bodySmall) },
                        singleLine = true,
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Очистить", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlatFilterPill(
                            label = "Все счета",
                            selected = state.filterAccountId == null,
                            onClick = { viewModel.setFilterAccount(null) }
                        )
                        state.allAccounts.forEach { acc ->
                            FlatFilterPill(
                                label = acc.name,
                                selected = state.filterAccountId == acc.id,
                                onClick = { viewModel.setFilterAccount(acc.id) }
                            )
                        }
                    }
                    HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp)
            ) {
                // Flat Hero block (no outer card!)
                item(key = "hero") {
                    val net = state.monthlyIncome.subtract(state.monthlyExpense)
                    val heroAmount = when (state.heroMetric) {
                        HeroMetric.EXPENSE -> state.monthlyExpense
                        HeroMetric.INCOME -> state.monthlyIncome
                        HeroMetric.NET -> net
                    }
                    val heroColor = when (state.heroMetric) {
                        HeroMetric.INCOME -> c.income
                        HeroMetric.NET -> if (net >= BigDecimal.ZERO) c.income else c.expense
                        HeroMetric.EXPENSE -> c.text
                    }
                    val monthName = DateFormatters.formatMonthYear(state.selectedMonth)
                        .substringBefore(" ")
                        .lowercase()
                    val metricOptions = listOf(
                        DropdownOption(HeroMetric.EXPENSE, "Расходы", CurrencyConverter.formatDisplayCurrency(state.monthlyExpense, state.displayCurrency)),
                        DropdownOption(HeroMetric.INCOME, "Доходы", CurrencyConverter.formatDisplayCurrency(state.monthlyIncome, state.displayCurrency)),
                        DropdownOption(HeroMetric.NET, "Итог (баланс)", CurrencyConverter.formatDisplayCurrency(net, state.displayCurrency))
                    )
                    val otherCurrencies = DisplayCurrency.entries.filter { it != state.displayCurrency }
                    val convertedHero = remember(heroAmount, state.displayCurrency, state.ratesMap) {
                        val snap = CurrencyConverter.snapshotFromMap(state.displayCurrency.code, state.ratesMap)
                        CurrencyConverter.convert(heroAmount, state.displayCurrency.code, snap)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        KopilochkaDropdownPill(
                            label = "${state.heroMetric.labelRu.substringBefore(" (")} · $monthName",
                            options = metricOptions,
                            selected = state.heroMetric,
                            onSelect = viewModel::setHeroMetric,
                            borderless = true
                        )
                        Text(
                            text = CurrencyConverter.formatDisplayCurrency(heroAmount, state.displayCurrency),
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = heroColor,
                            style = TabularStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = otherCurrencies.joinToString("  ·  ") { cur ->
                                CurrencyConverter.formatDisplayCurrency(convertedHero.get(cur), cur)
                            },
                            style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                            color = c.muted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val activeAccountName = state.allAccounts.firstOrNull { it.id == state.filterAccountId }?.name
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (showRatesAndAccounts || activeAccountName != null) c.accentSoft else c.surface)
                                .border(
                                    1.dp,
                                    if (showRatesAndAccounts || activeAccountName != null) c.accent else c.divider,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { showRatesAndAccounts = !showRatesAndAccounts }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (activeAccountName != null) "Курсы и счета · $activeAccountName" else "Курсы и счета",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (showRatesAndAccounts || activeAccountName != null) c.accent else c.muted
                            )
                            Icon(
                                imageVector = if (showRatesAndAccounts) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showRatesAndAccounts) "Свернуть курсы и счета" else "Раскрыть курсы и счета",
                                tint = if (showRatesAndAccounts || activeAccountName != null) c.accent else c.muted,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        AnimatedVisibility(visible = showRatesAndAccounts) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.surface)
                                    .border(1.dp, c.divider, RoundedCornerShape(14.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.bg)
                                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                                        .clickable { viewModel.refreshRates() }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (state.isRefreshingRates) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(13.dp),
                                            strokeWidth = 1.6.dp,
                                            color = c.accent
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = "Обновить курсы",
                                            tint = if (state.ratesAreApproximate) c.warnText else c.accent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    val rateOp = if (state.ratesAreApproximate) "≈" else "="
                                    val approxSuffix = if (state.ratesAreApproximate) " (прибл.)" else ""
                                    Text(
                                        text = "1 USDT $rateOp ${CurrencyConverter.formatGrouped(state.usdtToVnd, 0)} ₫ · ${CurrencyConverter.formatGrouped(state.usdtToRub, 2)} ₽$approxSuffix",
                                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                        color = if (state.ratesAreApproximate) c.warnText else c.muted
                                    )
                                }

                                if (state.trackedAccounts.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        state.trackedAccounts.forEach { account ->
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(c.bg)
                                                    .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                                                    .clickable { editingBalanceAccount = account }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = account.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.muted
                                                )
                                                Text(
                                                    text = CurrencyConverter.formatAmount(account.currentBalance, account.defaultCurrency),
                                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.text
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FlatFilterPill(
                                        label = "Все счета",
                                        selected = state.filterAccountId == null,
                                        onClick = { viewModel.setFilterAccount(null) }
                                    )
                                    state.allAccounts.forEach { acc ->
                                        FlatFilterPill(
                                            label = acc.name,
                                            selected = state.filterAccountId == acc.id,
                                            onClick = { viewModel.setFilterAccount(acc.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Slim single-row P2P suggestion banners
                itemsIndexed(
                    state.transferSuggestions,
                    key = { _, s -> "sug_${s.primary.id}_${s.paired.id}" }
                ) { _, suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.warnSoft)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = null,
                            tint = c.warnText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${suggestion.primaryAccountName} ↔ ${suggestion.pairedAccountName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.warnText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Склеить",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = c.warnText,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable {
                                viewModel.confirmTransferLink(suggestion.primary.id, suggestion.paired.id)
                            }
                        )
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Скрыть",
                            tint = c.warnText.copy(alpha = 0.75f),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable {
                                    viewModel.dismissTransferSuggestion(suggestion.primary.id, suggestion.paired.id)
                                }
                        )
                    }
                }

                // Persistent type filter chips
                item(key = "type_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val chips = listOf(
                            null to "Все",
                            TransactionType.EXPENSE to "Траты",
                            TransactionType.INCOME to "Доходы",
                            TransactionType.TRANSFER to "Переводы"
                        )
                        chips.forEach { (type, label) ->
                            val active = state.filterType == type
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (active) c.accent else c.surface)
                                    .border(
                                        1.dp,
                                        if (active) c.accent else c.divider,
                                        RoundedCornerShape(999.dp)
                                    )
                                    .clickable { viewModel.setFilterType(type) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (active) c.onAccent else c.muted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Flat day-grouped transaction list with hairline dividers
                if (state.groupedTransactions.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val hasTypeFilter = state.filterType != null
                            Text(
                                text = when {
                                    state.searchOpen -> "Ничего не найдено"
                                    hasTypeFilter -> "Нет операций в этом фильтре"
                                    else -> "Операций пока нет"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = c.text
                            )
                            Text(
                                text = if (hasTypeFilter) {
                                    "Попробуйте выбрать другой тип или сбросить фильтр"
                                } else {
                                    "Включите доступ к пушам в «Ещё» или нажмите «+» по центру внизу"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.muted
                            )
                            if (hasTypeFilter) {
                                TextButton(onClick = { viewModel.setFilterType(null) }) {
                                    Text("Показать все", color = c.accent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else {
                    state.groupedTransactions.forEach { (date, txs) ->
                        item(key = "hdr_$date") {
                            val dayTotal = state.dayFilteredTotals[date] ?: BigDecimal.ZERO
                            val dayPrefix = when (state.filterType) {
                                TransactionType.INCOME -> "+"
                                TransactionType.TRANSFER -> "↔ "
                                else -> "−"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 14.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = DateFormatters.formatDayHeader(date),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = c.muted
                                )
                                if (dayTotal > BigDecimal.ZERO) {
                                    Text(
                                        text = "$dayPrefix${CurrencyConverter.formatDisplayCurrency(dayTotal, state.displayCurrency)}",
                                        style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                                        color = if (state.filterType == TransactionType.INCOME) c.income else c.muted
                                    )
                                }
                            }
                        }

                        itemsIndexed(txs, key = { _, it -> it.entity.id }) { idx, item ->
                            if (idx > 0) {
                                HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                            }
                            FlatTransactionRow(
                                item = item,
                                primaryCurrency = state.displayCurrency,
                                onClick = {
                                    val tx = item.entity
                                    viewModel.loadEditorTransactions()
                                    editorInitial = TransactionEditorInitial(
                                        existingId = tx.id,
                                        type = runCatching { TransactionType.valueOf(tx.type) }
                                            .getOrDefault(TransactionType.EXPENSE),
                                        amount = tx.originalAmount.stripTrailingZeros().toPlainString(),
                                        currency = tx.originalCurrency,
                                        accountId = tx.accountId,
                                        categoryId = tx.categoryId,
                                        note = tx.note.orEmpty(),
                                        merchant = tx.merchant.orEmpty(),
                                        timestamp = tx.timestamp,
                                        source = tx.source,
                                        rawNotificationId = tx.rawNotificationId,
                                        counterpartyAccount = tx.counterpartyAccount
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    editorInitial?.let { initial ->
        TransactionEditorSheet(
            initial = initial,
            accounts = state.allAccounts,
            categories = state.allCategories,
            ratesMap = state.ratesMap,
            counterparties = state.counterparties,
            allTransactions = editorTransactions,
            onDismiss = { editorInitial = null },
            onSave = viewModel::saveTransaction,
            onDelete = viewModel::deleteTransaction,
            onSaveCounterparty = viewModel::saveCounterpartyFromEditor
        )
    }

    state.pendingRuleSuggestion?.let { suggestion ->
        LearnFromEditDialog(
            counterpartyAccount = suggestion.counterpartyAccount,
            suggestedKeyword = suggestion.suggestedKeyword,
            useAccountMatch = suggestion.useAccountMatch,
            newMerchant = suggestion.newMerchant,
            newCategoryId = suggestion.newCategoryId,
            newType = suggestion.newType,
            categories = state.allCategories,
            matchingPast = suggestion.matchingPast,
            onConditionChange = viewModel::updateRuleSuggestionCondition,
            onDismiss = viewModel::dismissRuleSuggestion,
            onConfirm = viewModel::confirmRuleSuggestion
        )
    }

    editingBalanceAccount?.let { account ->
        EditBalanceDialog(
            account = account,
            onDismiss = { editingBalanceAccount = null },
            onConfirm = { newBalance ->
                viewModel.updateAccountBalance(account.id, newBalance)
                editingBalanceAccount = null
            }
        )
    }
}

@Composable
private fun FlatFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val c = KopilochkaTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) c.accentSoft else Color.Transparent)
            .border(1.dp, if (selected) c.accent else c.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) c.accent else c.muted,
            maxLines = 1
        )
    }
}

@Composable
private fun FlatTransactionRow(
    item: TransactionUiItem,
    primaryCurrency: DisplayCurrency,
    onClick: () -> Unit
) {
    val c = KopilochkaTheme.colors
    val tx = item.entity
    val catColor = Color(item.category?.colorHex ?: 0xFF64748B)
    val amountColor = when (tx.type) {
        TransactionType.INCOME.name -> c.income
        TransactionType.TRANSFER.name -> c.transfer
        else -> c.text
    }
    val prefix = when (tx.type) {
        TransactionType.INCOME.name -> "+"
        TransactionType.TRANSFER.name -> "↔ "
        else -> "−"
    }
    val convTarget = if (tx.originalCurrency.equals(primaryCurrency.code, ignoreCase = true)) {
        if (primaryCurrency == DisplayCurrency.VND) DisplayCurrency.USD else DisplayCurrency.VND
    } else {
        primaryCurrency
    }
    val titleText = tx.merchant?.takeIf { it.isNotBlank() }
        ?: item.category?.name
        ?: item.account?.name
        ?: "Операция"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(catColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = CategoryIcons.resolve(item.category?.iconKey ?: "help"),
                contentDescription = null,
                tint = catColor,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    item.category?.name,
                    item.account?.name?.takeIf { !it.equals(titleText, ignoreCase = true) },
                    DateFormatters.formatTime(tx.timestamp)
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "$prefix${CurrencyConverter.formatAmount(tx.originalAmount, tx.originalCurrency)}",
                style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                fontWeight = FontWeight.SemiBold,
                color = amountColor,
                maxLines = 1
            )
            Text(
                text = if (item.missingRate) {
                    "нет курса"
                } else {
                    "≈ ${CurrencyConverter.formatDisplayCurrency(item.converted.get(convTarget), convTarget)}"
                },
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = if (item.missingRate) c.warnText else c.muted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EditBalanceDialog(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (BigDecimal) -> Unit
) {
    val c = KopilochkaTheme.colors
    var text by remember { mutableStateOf(account.currentBalance.stripTrailingZeros().toPlainString()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("Баланс: ${account.name}", color = c.text) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                label = { Text("Сумма (${account.defaultCurrency})") },
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                onClick = {
                    val parsed = AmountParser.parse(text)
                    if (parsed == null) {
                        error = "Некорректная сумма"
                    } else {
                        onConfirm(parsed)
                    }
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", color = c.muted) }
        }
    )
}
