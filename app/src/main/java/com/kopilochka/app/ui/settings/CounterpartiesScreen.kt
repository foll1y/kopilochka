package com.kopilochka.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.ui.components.CategoryIcons
import com.kopilochka.app.ui.components.SaveCounterpartyDialog
import com.kopilochka.app.ui.theme.KopilochkaTheme
import com.kopilochka.app.ui.theme.TabularStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CounterpartiesScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val c = KopilochkaTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val cleanupCount by viewModel.legacyCleanupCount.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var editingItem by remember { mutableStateOf<CounterpartyEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }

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
                title = { Text("Контрагенты и счета", color = c.text) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = c.text)
                    }
                },
                actions = {
                    TextButton(onClick = viewModel::requestLegacyCleanupPreview) {
                        Icon(
                            Icons.Default.AutoFixHigh,
                            contentDescription = null,
                            tint = c.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = " Очистить",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                containerColor = c.accent,
                contentColor = c.onAccent,
                onClick = {
                    editingItem = null
                    showDialog = true
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = "Добавить контрагента")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (state.counterparties.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(c.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = c.muted, modifier = Modifier.size(28.dp))
                }
                Text(
                    text = "Сохранённых контрагентов пока нет",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text,
                    modifier = Modifier.padding(top = 12.dp)
                )
                Text(
                    text = "Добавьте счёт вручную кнопкой «+» или нажмите «Запомнить счёт» в любой операции — новые пуши будут сразу подставлять имя и категорию.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.counterparties, key = { it.id }) { item ->
                    val category = item.defaultCategoryId?.let { categoriesById[it] }
                    val catColor = Color(category?.colorHex ?: 0xFF64748B)
                    val typeLabel = when (item.defaultType) {
                        TransactionType.EXPENSE.name -> "Расход"
                        TransactionType.INCOME.name -> "Доход"
                        TransactionType.TRANSFER.name -> "Перевод"
                        else -> null
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(16.dp))
                            .clickable {
                                editingItem = item
                                showDialog = true
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(catColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (category != null) CategoryIcons.resolve(category.iconKey) else Icons.Default.Person,
                                contentDescription = null,
                                tint = catColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = c.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildList {
                                item.accountNumber?.let { add("Счёт $it") }
                                item.matchKeyword?.let { add("«$it»") }
                            }.joinToString(" · ")
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = c.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val defaults = listOfNotNull(category?.name, typeLabel).joinToString(" · ")
                            if (defaults.isNotEmpty()) {
                                Text(
                                    text = defaults,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        SaveCounterpartyDialog(
            existing = editingItem,
            categories = state.categories,
            allTransactions = state.allTransactions,
            onDismiss = { showDialog = false },
            onSave = { name, accNum, kw, catId, defType, note, applyToPast, matches ->
                viewModel.saveCounterparty(
                    existing = editingItem,
                    displayName = name,
                    accountNumber = accNum,
                    matchKeyword = kw,
                    defaultCategoryId = catId,
                    defaultType = defType,
                    note = note,
                    applyToPast = applyToPast,
                    matches = matches
                )
                showDialog = false
            },
            onDelete = editingItem?.let { item ->
                {
                    viewModel.deleteCounterparty(item.id)
                    showDialog = false
                }
            }
        )
    }

    cleanupCount?.let { count ->
        AlertDialog(
            onDismissRequest = viewModel::dismissLegacyCleanupPreview,
            containerColor = c.surface,
            title = { Text("Очистить старые названия?", color = c.text) },
            text = {
                Text(
                    text = if (count > 0) {
                        "Найдено операций из пушей, где можно убрать номера счетов и банковский мусор (или применить сохранённых контрагентов): $count."
                    } else {
                        "Все названия операций уже очищены — менять нечего."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted
                )
            },
            confirmButton = {
                if (count > 0) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        onClick = viewModel::applyLegacyCleanup
                    ) {
                        Text("Очистить ($count)")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissLegacyCleanupPreview) {
                    Text(if (count > 0) "Отмена" else "Закрыть", color = c.muted)
                }
            }
        )
    }
}
