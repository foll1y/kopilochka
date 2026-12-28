package com.kopilochka.app.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.data.backup.ImportMode
import com.kopilochka.app.domain.model.AccentPreset
import com.kopilochka.app.domain.model.AppThemeMode
import com.kopilochka.app.service.KopilochkaNotificationListenerService
import com.kopilochka.app.ui.theme.KopilochkaTheme
import java.time.LocalDate

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(
    onOpenTrackedApps: () -> Unit,
    onOpenCounterparties: () -> Unit,
    onOpenTransactionRules: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenRates: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val c = KopilochkaTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var notificationAccessGranted by remember {
        mutableStateOf(KopilochkaNotificationListenerService.isNotificationAccessEnabled(context))
    }
    var ignoringBattery by remember {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var confirmReplaceAllUri by remember { mutableStateOf<Uri?>(null) }
    var diagnosticsExpanded by remember {
        mutableStateOf(!(notificationAccessGranted && ignoringBattery))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAccessGranted =
                    KopilochkaNotificationListenerService.isNotificationAccessEnabled(context)
                ignoringBattery = isIgnoringBatteryOptimizations(context)
                if (!(notificationAccessGranted && ignoringBattery)) {
                    diagnosticsExpanded = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportJson) }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> pendingImportUri = uri }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let(viewModel::exportCsv) }

    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(c.bg)
                .statusBarsPadding()
                .padding(bottom = padding.calculateBottomPadding()),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Настройки",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = c.text
                )
            }

            // Collapsible listener diagnostics block
            item {
                val allOk = notificationAccessGranted && ignoringBattery
                val bannerBg = if (notificationAccessGranted) c.accentSoft else c.warnSoft
                val bannerFg = if (notificationAccessGranted) c.accent else c.warnText
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(bannerBg)
                        .clickable { diagnosticsExpanded = !diagnosticsExpanded }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (notificationAccessGranted) c.accent else c.warnText),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (notificationAccessGranted) Icons.Default.Check else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (notificationAccessGranted) c.onAccent else Color.Black,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = if (notificationAccessGranted) "Перехватчик активен" else "Нужен доступ к пушам",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = bannerFg
                                )
                                if (!diagnosticsExpanded) {
                                    Text(
                                        text = if (allOk) "Диагностика · всё в порядке" else "Требуется настройка",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.muted
                                    )
                                }
                            }
                        }
                        Icon(
                            imageVector = if (diagnosticsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Диагностика перехватчика",
                            tint = c.muted,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (diagnosticsExpanded) {
                        Text(
                            text = when {
                                allOk -> "Доступ к уведомлениям выдан · батарея без ограничений"
                                notificationAccessGranted -> "Доступ выдан, но оптимизация батареи может останавливать перехватчик"
                                else -> "Разрешите чтение уведомлений, чтобы операции подхватывались автоматически"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.bg.copy(alpha = 0.55f))
                                .clickable {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Настройки доступа к уведомлениям",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = c.text
                            )
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = c.muted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (!ignoringBattery) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.bg.copy(alpha = 0.55f))
                                    .clickable {
                                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                        runCatching { context.startActivity(intent) }.onFailure {
                                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = c.warnText, modifier = Modifier.size(16.dp))
                                Text(
                                    "Отключить оптимизацию батареи",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = c.text
                                )
                            }
                        }
                    }
                }
            }

            // Appearance section: Theme mode, 6-color Accent Picker, Material You toggle
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "ВНЕШНИЙ ВИД",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = c.muted,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(18.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Тема", style = MaterialTheme.typography.bodyMedium, color = c.text)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.bg)
                                    .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                AppThemeMode.entries.forEach { mode ->
                                    val active = state.prefs.themeMode == mode
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (active) c.accent else Color.Transparent)
                                            .clickable { viewModel.setThemeMode(mode) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = mode.labelRu,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (active) c.onAccent else c.muted
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = c.divider, thickness = 0.8.dp)

                        // Accent Color Picker (3x2 grid)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Акцентный цвет", style = MaterialTheme.typography.bodyMedium, color = c.text)
                                if (state.prefs.useDynamicColor) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.accentSoft)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Системный", style = MaterialTheme.typography.labelSmall, color = c.accent)
                                    }
                                } else {
                                    Text(
                                        state.prefs.accentPreset.labelRu,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.muted
                                    )
                                }
                            }

                            AccentPreset.entries.chunked(3).forEach { rowPresets ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowPresets.forEach { preset ->
                                        val selected = !state.prefs.useDynamicColor && state.prefs.accentPreset == preset
                                        val swatch = Color(preset.swatchHex)
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (selected) c.accentSoft else Color.Transparent)
                                                .alpha(if (state.prefs.useDynamicColor) 0.55f else 1f)
                                                .clickable { viewModel.setAccentPreset(preset) }
                                                .padding(vertical = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(swatch)
                                                    .then(
                                                        if (selected) {
                                                            Modifier.border(2.5.dp, c.text, CircleShape)
                                                        } else Modifier
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (selected) {
                                                    Icon(
                                                        Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = if (preset == AccentPreset.MONO && c.isDark) Color(0xFF0E1116) else Color.White,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = preset.labelRu,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) c.text else c.muted,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = c.divider, thickness = 0.8.dp)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setUseDynamicColor(!state.prefs.useDynamicColor) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Цвета Material You", style = MaterialTheme.typography.bodyMedium, color = c.text)
                                Text(
                                    "Динамическая палитра Android 12+",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.muted
                                )
                            }
                            Switch(
                                checked = state.prefs.useDynamicColor,
                                onCheckedChange = viewModel::setUseDynamicColor,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = c.onAccent,
                                    checkedTrackColor = c.accent
                                )
                            )
                        }
                    }
                }
            }

            // Main settings menu group
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(18.dp))
                ) {
                    FlatSettingsRow(
                        icon = Icons.Default.Apps,
                        title = "Счета и приложения",
                        subtitle = "${state.accounts.count { it.isEnabled }} активных источников",
                        onClick = onOpenTrackedApps
                    )
                    HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                    FlatSettingsRow(
                        icon = Icons.Default.Person,
                        title = "Контрагенты и счета",
                        subtitle = "${state.counterparties.size} сохранённых шаблонов",
                        onClick = onOpenCounterparties
                    )
                    HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                    FlatSettingsRow(
                        icon = Icons.Default.Tune,
                        title = "Правила операций",
                        subtitle = "${state.transactionRules.count { it.isEnabled }} активных правил · конструктор без regex",
                        onClick = onOpenTransactionRules
                    )
                    HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                    FlatSettingsRow(
                        icon = Icons.Default.Category,
                        title = "Категории",
                        subtitle = "${state.categories.size} категорий · ${state.categoryRules.size} ключевых слов",
                        onClick = onOpenCategories
                    )
                    HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                    FlatSettingsRow(
                        icon = Icons.Default.CurrencyExchange,
                        title = "Курсы USDT",
                        subtitle = "P2P, рынок, спред и ручные оверрайды",
                        onClick = onOpenRates
                    )
                }
            }

            // Backup & export group
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "БЭКАП И ЭКСПОРТ",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = c.muted,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(18.dp))
                    ) {
                        FlatSettingsRow(
                            icon = Icons.Default.Upload,
                            title = "Экспорт бэкапа (.json)",
                            subtitle = "Все счета, операции, категории, правила и пуши",
                            onClick = {
                                exportJsonLauncher.launch("kopilochka_backup_${LocalDate.now()}.json")
                            }
                        )
                        HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                        FlatSettingsRow(
                            icon = Icons.Default.Download,
                            title = "Импорт бэкапа (.json)",
                            subtitle = "Объединить по UUID или заменить всё",
                            onClick = {
                                importJsonLauncher.launch(arrayOf("application/json", "*/*"))
                            }
                        )
                        HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                        FlatSettingsRow(
                            icon = Icons.Default.TableChart,
                            title = "Экспорт отчёта (.csv)",
                            subtitle = "Для Excel / Google Таблиц с USD, RUB и VND",
                            onClick = {
                                exportCsvLauncher.launch("kopilochka_report_${LocalDate.now()}.csv")
                            }
                        )
                    }
                }
            }
        }
    }

    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            containerColor = c.surface,
            title = { Text("Импорт бэкапа", color = c.text) },
            text = {
                Text(
                    "Объединить записи по UUID (более свежие изменения побеждают) или полностью заменить текущие данные?",
                    color = c.muted
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    onClick = {
                        viewModel.importJson(uri, ImportMode.MERGE)
                        pendingImportUri = null
                    }
                ) { Text("Объединить") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { pendingImportUri = null }) { Text("Отмена", color = c.muted) }
                    OutlinedButton(onClick = {
                        confirmReplaceAllUri = uri
                        pendingImportUri = null
                    }) { Text("Заменить всё") }
                }
            }
        )
    }

    confirmReplaceAllUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmReplaceAllUri = null },
            containerColor = c.surface,
            title = { Text("Заменить все данные?", color = c.expense, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Все текущие операции, счета, категории, контрагенты и правила будут безвозвратно удалены и заменены данными из файла бэкапа. Продолжить?",
                    color = c.muted
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = c.expense, contentColor = Color.White),
                    onClick = {
                        viewModel.importJson(uri, ImportMode.REPLACE_ALL)
                        confirmReplaceAllUri = null
                    }
                ) { Text("Да, заменить всё") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplaceAllUri = null }) { Text("Отмена", color = c.muted) }
            }
        )
    }
}

@Composable
private fun FlatSettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val c = KopilochkaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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
            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.text)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = c.muted,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}
