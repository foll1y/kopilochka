package com.kopilochka.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import com.kopilochka.app.domain.parser.AmountParser
import com.kopilochka.app.domain.parser.KnownPackages
import com.kopilochka.app.domain.rules.RetroactiveMatch
import com.kopilochka.app.domain.rules.TransactionRuleEngine
import com.kopilochka.app.ui.components.RetroactiveMatchPreviewLine
import com.kopilochka.app.ui.theme.KopilochkaTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionRulesScreen(
    prefillPackage: String = "",
    prefillSample: String = "",
    onBack: () -> Unit,
    onOpenParserRules: (packageName: String, sampleText: String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val c = KopilochkaTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val accountsById = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }

    var editingRule by remember { mutableStateOf<TransactionRuleEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var handledPrefill by remember(prefillPackage, prefillSample) { mutableStateOf(false) }

    LaunchedEffect(prefillSample, state.accounts) {
        if (!handledPrefill && prefillSample.isNotBlank() && state.accounts.isNotEmpty()) {
            handledPrefill = true
            val groupId = KnownPackages.groupIdForPackage(prefillPackage)
            val matchedAccount = state.accounts.firstOrNull { it.packageName.equals(prefillPackage, true) }
                ?: groupId?.let { gid -> state.accounts.firstOrNull { it.id == gid } }
            val cleaned = MerchantCleaner.analyze(
                rawNote = null,
                rawTitle = null,
                rawText = prefillSample,
                ownAccountNumber = matchedAccount?.accountNumber,
                fallbackAccountName = matchedAccount?.name.orEmpty()
            )
            val now = System.currentTimeMillis()
            editingRule = TransactionRuleEntity(
                id = "",
                name = "",
                textContains = cleaned.cleanKeyword,
                counterpartyAccount = cleaned.counterpartyAccount,
                sourceAccountId = matchedAccount?.id,
                createdAt = now,
                updatedAt = now
            )
            showEditor = true
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        containerColor = c.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.bg),
                title = { Text("Правила операций", color = c.text) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = c.text)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                containerColor = c.accent,
                contentColor = c.onAccent,
                onClick = {
                    editingRule = null
                    showEditor = true
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = "Добавить правило")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.transactionRules.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(18.dp))
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = c.muted, modifier = Modifier.size(28.dp))
                        Text(
                            text = "Гибких правил пока нет",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = c.text
                        )
                        Text(
                            text = "Собирайте условия без regex: текст, счёт, банк, сумма → название, категория, тип или игнор.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted
                        )
                    }
                }
            } else {
                items(state.transactionRules, key = { it.id }) { rule ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(16.dp))
                            .clickable {
                                editingRule = rule
                                showEditor = true
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = rule.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = c.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Switch(
                                checked = rule.isEnabled,
                                onCheckedChange = { viewModel.toggleTransactionRule(rule, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = c.onAccent,
                                    checkedTrackColor = c.accent
                                )
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            rule.textContains?.let {
                                RuleBadge(if (rule.useRegex) "/$it/" else "«$it»", isAction = false, isIgnore = false)
                            }
                            rule.counterpartyAccount?.let {
                                RuleBadge("Счёт …${it.takeLast(4)}", isAction = false, isIgnore = false)
                            }
                            rule.sourceAccountId?.let { id ->
                                RuleBadge(accountsById[id]?.name ?: id, isAction = false, isIgnore = false)
                            }
                            rule.matchType?.let {
                                RuleBadge(typeLabelRu(it), isAction = false, isIgnore = false)
                            }
                            if (rule.minAmount != null || rule.maxAmount != null) {
                                val rangeText = buildString {
                                    if (rule.minAmount != null) append("от ${rule.minAmount.stripTrailingZeros().toPlainString()} ")
                                    if (rule.maxAmount != null) append("до ${rule.maxAmount.stripTrailingZeros().toPlainString()}")
                                    rule.currency?.let { append(" $it") }
                                }.trim()
                                RuleBadge(rangeText, isAction = false, isIgnore = false)
                            } else if (!rule.currency.isNullOrBlank()) {
                                RuleBadge(rule.currency, isAction = false, isIgnore = false)
                            }

                            if (rule.actionIgnore) {
                                RuleBadge("Игнорировать", isAction = true, isIgnore = true)
                            } else {
                                rule.setMerchant?.let { RuleBadge("→ $it", isAction = true, isIgnore = false) }
                                rule.setCategoryId?.let { id ->
                                    RuleBadge(
                                        "→ ${categoriesById[id]?.name?.substringBefore(" /") ?: id}",
                                        isAction = true,
                                        isIgnore = false
                                    )
                                }
                                rule.setType?.let { RuleBadge("→ ${typeLabelRu(it)}", isAction = true, isIgnore = false) }
                            }
                        }
                    }
                }
            }

            item(key = "advanced_parser") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(16.dp))
                        .clickable { onOpenParserRules(prefillPackage, prefillSample) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(c.bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Code, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Расширенные: Regex-парсер и симулятор",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = c.text
                        )
                        Text(
                            text = "${state.parserRules.count { it.isEnabled }} активных regex-правил разбора пушей",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = c.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showEditor) {
        val isRealExisting = editingRule != null && editingRule!!.id.isNotBlank()
        TransactionRuleEditorSheet(
            existing = editingRule,
            isNew = !isRealExisting,
            accounts = state.accounts,
            categories = state.categories,
            allTransactions = state.allTransactions,
            onDismiss = { showEditor = false },
            onSave = { rule, applyToPast, matches ->
                viewModel.saveTransactionRule(rule, applyToPast, matches)
                showEditor = false
            },
            onDelete = if (isRealExisting) {
                {
                    viewModel.deleteTransactionRule(editingRule!!.id)
                    showEditor = false
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun RuleBadge(label: String, isAction: Boolean, isIgnore: Boolean) {
    val c = KopilochkaTheme.colors
    val bg = when {
        isIgnore -> c.warnSoft
        isAction -> c.accentSoft
        else -> c.bg
    }
    val fg = when {
        isIgnore -> c.expense
        isAction -> c.accent
        else -> c.muted
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isAction) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionRuleEditorSheet(
    existing: TransactionRuleEntity?,
    isNew: Boolean,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    allTransactions: List<TransactionEntity>,
    onDismiss: () -> Unit,
    onSave: (TransactionRuleEntity, applyToPast: Boolean, matches: List<RetroactiveMatch>) -> Unit,
    onDelete: (() -> Unit)?
) {
    val c = KopilochkaTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accountsById = remember(accounts) { accounts.associateBy { it.id } }
    val categoriesById = remember(categories) { categories.associateBy { it.id } }

    var textContains by remember { mutableStateOf(existing?.textContains.orEmpty()) }
    var counterpartyAccount by remember { mutableStateOf(existing?.counterpartyAccount.orEmpty()) }
    var sourceAccountId by remember { mutableStateOf(existing?.sourceAccountId) }
    var matchType by remember { mutableStateOf(existing?.matchType) }
    var minAmountText by remember { mutableStateOf(existing?.minAmount?.stripTrailingZeros()?.toPlainString().orEmpty()) }
    var maxAmountText by remember { mutableStateOf(existing?.maxAmount?.stripTrailingZeros()?.toPlainString().orEmpty()) }
    var currencyText by remember { mutableStateOf(existing?.currency.orEmpty()) }

    var actionIgnore by remember { mutableStateOf(existing?.actionIgnore ?: false) }
    var setMerchant by remember { mutableStateOf(existing?.setMerchant.orEmpty()) }
    var setCategoryId by remember { mutableStateOf(existing?.setCategoryId) }
    var setType by remember { mutableStateOf(existing?.setType) }

    var showAdvanced by remember { mutableStateOf(existing?.useRegex == true) }
    var useRegex by remember { mutableStateOf(existing?.useRegex ?: false) }
    var priorityText by remember { mutableStateOf((existing?.priority ?: 50).toString()) }
    var customName by remember { mutableStateOf(if (isNew) "" else existing?.name.orEmpty()) }

    var applyToPast by remember { mutableStateOf(!(existing?.actionIgnore ?: false)) }

    val regexInvalid = remember(useRegex, textContains) {
        useRegex && textContains.isNotBlank() && runCatching { Regex(textContains) }.isFailure
    }

    val draftRule = remember(
        textContains, counterpartyAccount, sourceAccountId, matchType,
        minAmountText, maxAmountText, currencyText, actionIgnore,
        setMerchant, setCategoryId, setType, useRegex, priorityText, customName
    ) {
        val now = System.currentTimeMillis()
        TransactionRuleEntity(
            id = if (!isNew && existing != null) existing.id else "draft_${UuidGenerator.newId(now)}",
            name = customName.trim(),
            textContains = textContains.trim().ifEmpty { null },
            counterpartyAccount = MerchantCleaner.normalizeAccountNumber(counterpartyAccount),
            sourceAccountId = sourceAccountId,
            matchType = matchType,
            minAmount = AmountParser.parse(minAmountText),
            maxAmount = AmountParser.parse(maxAmountText),
            currency = currencyText.trim().uppercase().ifEmpty { null },
            useRegex = useRegex,
            actionIgnore = actionIgnore,
            setMerchant = if (actionIgnore) null else setMerchant.trim().ifEmpty { null },
            setCategoryId = if (actionIgnore) null else setCategoryId,
            setType = if (actionIgnore) null else setType,
            priority = priorityText.toIntOrNull() ?: 50,
            isEnabled = existing?.isEnabled ?: true,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
    }

    val hasCondition = draftRule.textContains != null ||
        draftRule.counterpartyAccount != null ||
        draftRule.sourceAccountId != null ||
        draftRule.matchType != null ||
        draftRule.minAmount != null ||
        draftRule.maxAmount != null ||
        draftRule.currency != null

    val hasAction = draftRule.actionIgnore ||
        draftRule.setMerchant != null ||
        draftRule.setCategoryId != null ||
        draftRule.setType != null

    val matchingPast = remember(draftRule, allTransactions, regexInvalid) {
        if (!hasCondition || !hasAction || regexInvalid) {
            emptyList()
        } else {
            TransactionRuleEngine.findRetroactiveMatchesForRule(draftRule, allTransactions)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.bg,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isNew) "Новое правило" else "Редактировать правило",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.text
                )
                Row {
                    if (onDelete != null) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = c.expense)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = c.muted)
                    }
                }
            }

            // ЕСЛИ
            Text("ЕСЛИ", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = c.accent)

            OutlinedTextField(
                value = textContains,
                onValueChange = { textContains = it },
                label = { Text(if (useRegex) "Regex по тексту операции" else "Текст содержит") },
                placeholder = { Text("Например: Grab, Highlands, аренда") },
                isError = regexInvalid,
                supportingText = if (regexInvalid) {
                    { Text("Некорректный regex") }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = counterpartyAccount,
                onValueChange = { counterpartyAccount = it },
                label = { Text("Счёт контрагента (необязательно)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Банк / приложение", style = MaterialTheme.typography.labelSmall, color = c.muted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BuilderChip("Любой", sourceAccountId == null) { sourceAccountId = null }
                accounts.forEach { acc ->
                    BuilderChip(acc.name, sourceAccountId == acc.id) { sourceAccountId = acc.id }
                }
            }

            Text("Тип операции", style = MaterialTheme.typography.labelSmall, color = c.muted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    null to "Любой",
                    TransactionType.EXPENSE.name to "Расход",
                    TransactionType.INCOME.name to "Доход",
                    TransactionType.TRANSFER.name to "Перевод"
                ).forEach { (code, label) ->
                    BuilderChip(label, matchType == code) { matchType = code }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = minAmountText,
                    onValueChange = { minAmountText = it },
                    label = { Text("Сумма от") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = maxAmountText,
                    onValueChange = { maxAmountText = it },
                    label = { Text("Сумма до") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = currencyText,
                    onValueChange = { currencyText = it.uppercase() },
                    label = { Text("Валюта") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
            }

            // ТОГДА
            Text(
                "ТОГДА",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = c.accent,
                modifier = Modifier.padding(top = 4.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.surface)
                    .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                listOf(false to "Изменить операцию", true to "Игнорировать пуш").forEach { (isIgn, label) ->
                    val active = actionIgnore == isIgn
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) (if (isIgn) c.expense else c.accent) else c.surface)
                            .clickable {
                                actionIgnore = isIgn
                                applyToPast = !isIgn
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) c.onAccent else c.muted
                        )
                    }
                }
            }

            if (!actionIgnore) {
                OutlinedTextField(
                    value = setMerchant,
                    onValueChange = { setMerchant = it },
                    label = { Text("Новое название (необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Категория", style = MaterialTheme.typography.labelSmall, color = c.muted)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BuilderChip("Не менять", setCategoryId == null) { setCategoryId = null }
                    categories.forEach { cat ->
                        BuilderChip(cat.name.substringBefore(" /"), setCategoryId == cat.id) { setCategoryId = cat.id }
                    }
                }

                Text("Тип", style = MaterialTheme.typography.labelSmall, color = c.muted)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        null to "Не менять",
                        TransactionType.EXPENSE.name to "Расход",
                        TransactionType.INCOME.name to "Доход",
                        TransactionType.TRANSFER.name to "Перевод"
                    ).forEach { (code, label) ->
                        BuilderChip(label, setType == code) { setType = code }
                    }
                }
            }

            // Live retroactive preview
            if (matchingPast.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (actionIgnore) c.warnSoft else c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { applyToPast = !applyToPast }
                    ) {
                        Checkbox(checked = applyToPast, onCheckedChange = { applyToPast = it })
                        Text(
                            text = if (actionIgnore) {
                                "Удалить ${matchingPast.size} прошлых операций (откатится баланс)"
                            } else {
                                "Применить к ${matchingPast.size} прошлым операциям"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (actionIgnore) c.warnText else c.text
                        )
                    }
                    matchingPast.take(5).forEach { match ->
                        RetroactiveMatchPreviewLine(match, categoriesById)
                    }
                }
            } else if (hasCondition && hasAction && !regexInvalid) {
                Text(
                    text = "По прошлым операциям совпадений пока нет — правило применится к новым пушам.",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted
                )
            }

            // Collapsible Advanced section
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Расширенные", style = MaterialTheme.typography.labelMedium, color = c.muted)
                Icon(
                    if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = c.muted,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { useRegex = !useRegex }
                    ) {
                        Checkbox(checked = useRegex, onCheckedChange = { useRegex = it })
                        Text(
                            "Использовать Regex в поле «Текст содержит»",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.text
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            label = { Text("Название правила") },
                            placeholder = { Text("Автоматически") },
                            singleLine = true,
                            modifier = Modifier.weight(1.6f)
                        )
                        OutlinedTextField(
                            value = priorityText,
                            onValueChange = { priorityText = it },
                            label = { Text("Приоритет") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                }
            }

            Button(
                enabled = hasCondition && hasAction && !regexInvalid,
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                onClick = {
                    val now = System.currentTimeMillis()
                    val finalId = if (!isNew && existing != null) existing.id else UuidGenerator.newId(now)
                    val base = draftRule.copy(id = finalId)
                    val finalName = customName.trim().ifEmpty {
                        TransactionRuleEngine.generateRuleName(base, accountsById, categoriesById)
                    }
                    onSave(base.copy(name = finalName), applyToPast && matchingPast.isNotEmpty(), matchingPast)
                }
            ) {
                Text("Сохранить правило", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun BuilderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = KopilochkaTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) c.accent else c.surface)
            .border(1.dp, if (selected) c.accent else c.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) c.onAccent else c.muted,
            maxLines = 1
        )
    }
}

private fun typeLabelRu(code: String): String = when (code) {
    TransactionType.EXPENSE.name -> "Расход"
    TransactionType.INCOME.name -> "Доход"
    TransactionType.TRANSFER.name -> "Перевод"
    else -> code
}
