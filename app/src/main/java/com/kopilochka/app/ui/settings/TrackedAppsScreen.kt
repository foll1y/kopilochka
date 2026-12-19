package com.kopilochka.app.ui.settings

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.data.local.entity.AccountEntity

private data class InstalledAppItem(val label: String, val packageName: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackedAppsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var pickedPackage by remember { mutableStateOf("") }
    var pickedName by remember { mutableStateOf("") }

    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    androidx.compose.runtime.LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Счета и приложения") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                pickedPackage = ""
                pickedName = ""
                editingAccount = null
                showCreateDialog = true
            }) {
                Icon(Icons.Default.Add, contentDescription = "Добавить счёт")
            }
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Button(
                        onClick = {
                            val installed = loadLauncherApps(context.packageManager)
                                .map { it.packageName }
                                .toSet()
                            viewModel.autoBindInstalledPackages(installed)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Автопоиск банков и бирж")
                    }
                    OutlinedButton(
                        onClick = { showAppPicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Apps, contentDescription = null)
                        Text("  Выбрать установленное приложение")
                    }
                }
            }

            items(state.accounts, key = { it.id }) { account ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            editingAccount = account
                            pickedName = account.name
                            pickedPackage = account.packageName.orEmpty()
                            showCreateDialog = true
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
                            Text(account.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = listOfNotNull(
                                    account.sourceType,
                                    account.defaultCurrency,
                                    if (account.trackBalance) "учёт баланса" else "только поток"
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!account.packageName.isNullOrBlank()) {
                                Text(
                                    text = account.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Switch(
                            checked = account.isEnabled,
                            onCheckedChange = { viewModel.toggleAccountEnabled(account, it) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AccountEditorDialog(
            existing = editingAccount,
            initialName = pickedName,
            initialPackage = pickedPackage,
            onDismiss = { showCreateDialog = false },
            onSave = { name, sourceType, pkg, cur, track ->
                viewModel.saveAccount(editingAccount, name, sourceType, pkg, cur, track)
                showCreateDialog = false
            },
            onDelete = editingAccount?.let { acc ->
                {
                    viewModel.deleteAccount(acc.id)
                    showCreateDialog = false
                }
            }
        )
    }

    if (showAppPicker) {
        val installedApps = remember { loadLauncherApps(context.packageManager) }
        var search by remember { mutableStateOf("") }
        val filtered = installedApps.filter {
            search.isBlank() ||
                it.label.contains(search, ignoreCase = true) ||
                it.packageName.contains(search, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text("Выберите приложение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Поиск") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            ListItem(
                                headlineContent = { Text(app.label) },
                                supportingContent = { Text(app.packageName) },
                                modifier = Modifier.clickable {
                                    pickedName = app.label
                                    pickedPackage = app.packageName
                                    editingAccount = null
                                    showAppPicker = false
                                    showCreateDialog = true
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) { Text("Закрыть") }
            }
        )
    }
}

@Composable
private fun AccountEditorDialog(
    existing: AccountEntity?,
    initialName: String,
    initialPackage: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String?, String, Boolean) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(existing?.name ?: initialName) }
    var packageName by remember { mutableStateOf(existing?.packageName ?: initialPackage) }
    var sourceType by remember { mutableStateOf(existing?.sourceType ?: if (initialPackage.isNotBlank()) "BANK" else "CASH") }
    var currency by remember { mutableStateOf(existing?.defaultCurrency ?: "VND") }
    var trackBalance by remember { mutableStateOf(existing?.trackBalance ?: (sourceType != "EXCHANGE")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (existing == null) "Новый счёт" else "Редактировать счёт")
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val types = listOf("BANK" to "Банк", "EXCHANGE" to "Биржа", "CASH" to "Нал")
                    types.forEachIndexed { idx, (code, label) ->
                        SegmentedButton(
                            selected = sourceType == code,
                            onClick = {
                                sourceType = code
                                if (existing == null) trackBalance = code != "EXCHANGE"
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, types.size)
                        ) { Text(label) }
                    }
                }
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("Package Name (необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = currency,
                    onValueChange = { currency = it.uppercase() },
                    label = { Text("Валюта по умолчанию") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { trackBalance = !trackBalance }
                ) {
                    Checkbox(checked = trackBalance, onCheckedChange = { trackBalance = it })
                    Text("Вести учёт остатка (баланса)")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onSave(name, sourceType, packageName, currency, trackBalance) }
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

private fun loadLauncherApps(pm: PackageManager): List<InstalledAppItem> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString() ?: pkg
            InstalledAppItem(label, pkg)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}
