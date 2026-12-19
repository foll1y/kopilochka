package com.kopilochka.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.domain.model.UuidGenerator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParserRulesScreen(
    prefillPackage: String = "",
    prefillText: String = "",
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var simPackage by remember(prefillPackage) {
        mutableStateOf(prefillPackage.ifBlank { DefaultIds.PKG_VIETINBANK })
    }
    var simTitle by remember { mutableStateOf("") }
    var simText by remember(prefillText) {
        mutableStateOf(
            prefillText.ifBlank {
                "VietinBank:20/12/2026 03:02\nTK:107888445016\nGD:-148,000 VND\nSDC:18,238 VND\nND:MoMo CASHIN 0562137304 162915113790 2009"
            }
        )
    }

    var editingRule by remember { mutableStateOf<ParserRuleEntity?>(null) }
    var showRuleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Парсер и симулятор") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editingRule = null
                showRuleDialog = true
            }) {
                Icon(Icons.Default.Add, contentDescription = "Добавить правило")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Симулятор уведомлений",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = {
                                    simPackage = DefaultIds.PKG_VIETINBANK
                                    simTitle = "Уведомление пользовательского приложения"
                                    simText = "VietinBank:20/12/2026 03:02\nTK:107888445016\nGD:-148,000 VND\nSDC:18,238 VND\nND:MoMo CASHIN 0562137304"
                                },
                                label = { Text("VietinBank −") }
                            )
                            AssistChip(
                                onClick = {
                                    simPackage = DefaultIds.PKG_VIETINBANK
                                    simTitle = ""
                                    simText = "VietinBank:20/12/2026 02:56\nTK:107888445016\nGD:+140,000 VND\nSDC:166,238 VND\nND:140D61220R6Q9K5H"
                                },
                                label = { Text("VietinBank +") }
                            )
                            AssistChip(
                                onClick = {
                                    simPackage = DefaultIds.PKG_BINANCE
                                    simTitle = "You made a payment via VietQR"
                                    simText = "You made a payment of 755000 VND via VietQR."
                                },
                                label = { Text("Binance QR") }
                            )
                            AssistChip(
                                onClick = {
                                    simPackage = DefaultIds.PKG_BYBIT
                                    simTitle = "[P2P] unread message(s)"
                                    simText = "у вас есть непрочитанные сообщения. Нажмите, чтобы посмотреть."
                                },
                                label = { Text("Bybit шум") }
                            )
                        }

                        OutlinedTextField(
                            value = simPackage,
                            onValueChange = { simPackage = it },
                            label = { Text("Package Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = simTitle,
                            onValueChange = { simTitle = it },
                            label = { Text("Заголовок пуша") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = simText,
                            onValueChange = { simText = it },
                            label = { Text("Текст пуша") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.dryRunParse(simPackage, simTitle, simText) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Проверить") }
                            Button(
                                onClick = { viewModel.sendSimulationToPipeline(simPackage, simTitle, simText) },
                                modifier = Modifier.weight(1f)
                            ) { Text("В конвейер") }
                        }

                        state.lastSimulationResult?.let { result ->
                            Text(
                                text = result,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "Правила парсинга (${state.parserRules.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(state.parserRules, key = { it.id }) { rule ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            editingRule = rule
                            showRuleDialog = true
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${rule.action} • ${rule.transactionType} • ${rule.packageName.ifBlank { "*" }} • prio ${rule.priority}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                rule.regexPattern,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                        Switch(
                            checked = rule.isEnabled,
                            onCheckedChange = { viewModel.toggleParserRule(rule, it) }
                        )
                    }
                }
            }
        }
    }

    if (showRuleDialog) {
        ParserRuleEditorDialog(
            existing = editingRule,
            defaultPackage = prefillPackage,
            onDismiss = { showRuleDialog = false },
            onSave = { rule ->
                viewModel.saveParserRule(rule)
                showRuleDialog = false
            },
            onDelete = editingRule?.let { r ->
                {
                    viewModel.deleteParserRule(r.id)
                    showRuleDialog = false
                }
            }
        )
    }
}

@Composable
private fun ParserRuleEditorDialog(
    existing: ParserRuleEntity?,
    defaultPackage: String,
    onDismiss: () -> Unit,
    onSave: (ParserRuleEntity) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var packageName by remember { mutableStateOf(existing?.packageName ?: defaultPackage) }
    var action by remember { mutableStateOf(existing?.action ?: "MATCH") }
    var txType by remember { mutableStateOf(existing?.transactionType ?: "EXPENSE") }
    var regex by remember { mutableStateOf(existing?.regexPattern.orEmpty()) }
    var amountGroup by remember { mutableStateOf((existing?.amountGroup ?: 1).toString()) }
    var currencyGroup by remember { mutableStateOf((existing?.currencyGroup ?: 2).toString()) }
    var fixedCurrency by remember { mutableStateOf(existing?.fixedCurrency.orEmpty()) }
    var priority by remember { mutableStateOf((existing?.priority ?: 50).toString()) }
    var regexError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (existing == null) "Новое правило" else "Редактировать правило")
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("Package Name (пусто = любой)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("MATCH" to "Парсить", "IGNORE" to "Игнор").forEachIndexed { idx, (code, label) ->
                        SegmentedButton(
                            selected = action == code,
                            onClick = { action = code },
                            shape = SegmentedButtonDefaults.itemShape(idx, 2)
                        ) { Text(label) }
                    }
                }
                if (action == "MATCH") {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val types = listOf("EXPENSE" to "Расх", "INCOME" to "Дох", "AUTO" to "Авто")
                        types.forEachIndexed { idx, (code, label) ->
                            SegmentedButton(
                                selected = txType == code,
                                onClick = { txType = code },
                                shape = SegmentedButtonDefaults.itemShape(idx, types.size)
                            ) { Text(label) }
                        }
                    }
                }
                OutlinedTextField(
                    value = regex,
                    onValueChange = {
                        regex = it
                        regexError = null
                    },
                    label = { Text("Regex шаблон") },
                    isError = regexError != null,
                    supportingText = regexError?.let { msg -> { Text(msg) } },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (action == "MATCH") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amountGroup,
                            onValueChange = { amountGroup = it },
                            label = { Text("Группа суммы") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = currencyGroup,
                            onValueChange = { currencyGroup = it },
                            label = { Text("Группа валюты") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fixedCurrency,
                            onValueChange = { fixedCurrency = it.uppercase() },
                            label = { Text("Фикс. валюта") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = priority,
                            onValueChange = { priority = it },
                            label = { Text("Приоритет") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && regex.isNotBlank(),
                onClick = {
                    val valid = runCatching { Regex(regex) }.isSuccess
                    if (!valid) {
                        regexError = "Некорректный regex"
                        return@Button
                    }
                    val now = System.currentTimeMillis()
                    onSave(
                        existing?.copy(
                            name = name.trim(),
                            packageName = packageName.trim(),
                            action = action,
                            transactionType = txType,
                            regexPattern = regex,
                            amountGroup = amountGroup.toIntOrNull() ?: 0,
                            currencyGroup = currencyGroup.toIntOrNull() ?: 0,
                            fixedCurrency = fixedCurrency.trim().ifEmpty { null },
                            priority = priority.toIntOrNull() ?: 50,
                            updatedAt = now
                        ) ?: ParserRuleEntity(
                            id = UuidGenerator.newId(now),
                            name = name.trim(),
                            packageName = packageName.trim(),
                            action = action,
                            transactionType = txType,
                            regexPattern = regex,
                            amountGroup = amountGroup.toIntOrNull() ?: 0,
                            currencyGroup = currencyGroup.toIntOrNull() ?: 0,
                            fixedCurrency = fixedCurrency.trim().ifEmpty { null },
                            priority = priority.toIntOrNull() ?: 50,
                            isEnabled = true,
                            isBuiltIn = false,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
