package com.kopilochka.app.ui.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionSource
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.parser.KnownPackages
import com.kopilochka.app.domain.parser.ParserRuleSynthesizer
import com.kopilochka.app.ui.components.DateFormatters
import com.kopilochka.app.ui.components.TransactionEditorInitial
import com.kopilochka.app.ui.components.TransactionEditorSheet
import com.kopilochka.app.ui.theme.KopilochkaTheme
import com.kopilochka.app.ui.theme.TabularStyle

@Composable
fun InboxScreen(
    onOpenParserRule: (packageName: String, sampleText: String) -> Unit,
    viewModel: InboxViewModel = hiltViewModel()
) {
    val c = KopilochkaTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var editorInitial by remember { mutableStateOf<TransactionEditorInitial?>(null) }
    var pendingIgnoreParsed by remember { mutableStateOf<RawNotificationEntity?>(null) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Входящие",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = c.text
                    )
                    Text(
                        text = "События банков и бирж",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .clickable(enabled = !state.isReparsing) { viewModel.reparseUnparsed() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (state.isReparsing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 1.8.dp,
                            color = c.accent
                        )
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Перепроверить",
                            tint = c.accent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        "Перепроверить",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = c.text
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InboxFilter.entries.forEach { f ->
                    val active = state.filter == f
                    val label = when (f) {
                        InboxFilter.UNPARSED -> if (state.unparsedCount > 0) "${f.label} (${state.unparsedCount})" else f.label
                        InboxFilter.ALL -> "${f.label} (${state.allCount})"
                        else -> f.label
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) c.accent else c.surface)
                            .clickable { viewModel.setFilter(f) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (active) c.onAccent else c.muted
                        )
                    }
                }
            }

            HorizontalDivider(color = c.divider, thickness = 0.8.dp)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) {
                if (state.notifications.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Здесь чисто",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = c.text
                            )
                            Text(
                                "Новые уведомления от выбранных приложений появятся тут",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.muted
                            )
                        }
                    }
                } else {
                    itemsIndexed(state.notifications, key = { _, it -> it.id }) { idx, raw ->
                        if (idx > 0) {
                            HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                        }
                        FlatRawNotificationRow(
                            raw = raw,
                            linkedTx = raw.transactionId?.let { state.transactionsById[it] },
                            onConfirmSuggestion = { viewModel.confirmSuggestion(raw) },
                            onCreateTx = {
                                val groupId = KnownPackages.groupIdForPackage(raw.packageName)
                                val matchedAccount = state.accounts.firstOrNull {
                                    it.packageName.equals(raw.packageName, true)
                                } ?: groupId?.let { gid -> state.accounts.firstOrNull { it.id == gid } }
                                val sugType = raw.suggestedType?.let {
                                    runCatching { TransactionType.valueOf(it) }.getOrNull()
                                } ?: TransactionType.EXPENSE
                                val cleaned = MerchantCleaner.analyze(
                                    rawNote = null,
                                    rawTitle = raw.title,
                                    rawText = raw.text,
                                    ownAccountNumber = matchedAccount?.accountNumber,
                                    fallbackAccountName = raw.appLabel.ifBlank { matchedAccount?.name ?: "Операция" }
                                )
                                editorInitial = TransactionEditorInitial(
                                    type = sugType,
                                    amount = raw.suggestedAmount?.stripTrailingZeros()?.toPlainString().orEmpty(),
                                    currency = raw.suggestedCurrency ?: matchedAccount?.defaultCurrency ?: "VND",
                                    accountId = matchedAccount?.id ?: DefaultIds.ACC_CASH_VND,
                                    note = raw.text.take(140),
                                    merchant = cleaned.merchant,
                                    timestamp = raw.postTime,
                                    source = TransactionSource.NOTIFICATION.name,
                                    rawNotificationId = raw.id,
                                    rawNotificationPackage = raw.packageName,
                                    rawNotificationTitle = raw.title,
                                    rawNotificationText = raw.text,
                                    rawNotificationAppLabel = raw.appLabel,
                                    counterpartyAccount = cleaned.counterpartyAccount
                                )
                            },
                            onToRule = {
                                val sample = listOf(raw.title, raw.text).filter { it.isNotBlank() }.joinToString("\n")
                                onOpenParserRule(raw.packageName, sample)
                            },
                            onIgnore = { viewModel.markIgnored(raw.id) },
                            onIgnoreParsed = { pendingIgnoreParsed = raw },
                            onRestoreUnparsed = { viewModel.restoreToUnparsed(raw.id) }
                        )
                    }
                }
            }
        }
    }

    pendingIgnoreParsed?.let { raw ->
        val previewRule = remember(raw.id) {
            ParserRuleSynthesizer.synthesizeIgnoreRule(
                packageName = raw.packageName,
                appLabel = raw.appLabel,
                title = raw.title,
                text = raw.text
            )
        }
        var alsoIgnoreSimilar by remember(raw.id) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { pendingIgnoreParsed = null },
            containerColor = c.surface,
            titleContentColor = c.text,
            textContentColor = c.muted,
            title = {
                Text(
                    "Отправить в игнор?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (raw.transactionId != null) {
                            "Уведомление переместится в «Игнор», а созданная по нему операция будет удалена."
                        } else {
                            "Уведомление переместится в «Игнор»."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted
                    )
                    if (previewRule != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { alsoIgnoreSimilar = !alsoIgnoreSimilar }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = alsoIgnoreSimilar,
                                onCheckedChange = { alsoIgnoreSimilar = it }
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Игнорировать похожие пуши от ${raw.appLabel.ifBlank { raw.packageName }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.text
                                )
                                Text(
                                    text = previewRule.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.ignoreParsedNotification(raw, alsoIgnoreSimilar)
                        pendingIgnoreParsed = null
                    }
                ) {
                    Text("В игнор", color = c.expense, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingIgnoreParsed = null }) {
                    Text("Отмена", color = c.muted)
                }
            }
        )
    }

    editorInitial?.let { initial ->
        TransactionEditorSheet(
            initial = initial,
            accounts = state.accounts,
            categories = state.categories,
            ratesMap = state.ratesMap,
            onDismiss = { editorInitial = null },
            onSave = viewModel::createTransactionFromRaw,
            onLearnParserRule = viewModel::learnParserRule
        )
    }
}

@Composable
private fun FlatRawNotificationRow(
    raw: RawNotificationEntity,
    linkedTx: TransactionEntity?,
    onConfirmSuggestion: () -> Unit,
    onCreateTx: () -> Unit,
    onToRule: () -> Unit,
    onIgnore: () -> Unit,
    onIgnoreParsed: () -> Unit,
    onRestoreUnparsed: () -> Unit
) {
    val c = KopilochkaTheme.colors
    var showRawText by remember(raw.id) { mutableStateOf(false) }
    val hasSuggestion = raw.suggestedAmount != null && !raw.suggestedCurrency.isNullOrBlank()
    val ignoreReasonLabel = when (raw.matchedRuleId) {
        "heuristic_status" -> "Отказ / отмена"
        "heuristic_promo" -> "Реклама / промо"
        "heuristic_reminder" -> "Напоминание"
        "heuristic_security" -> "Безопасность"
        "heuristic_chat" -> "Сообщение"
        else -> "Игнор"
    }
    val (statusLabel, badgeBg, badgeFg) = when (raw.status) {
        RawNotificationStatus.PARSED.name -> Triple("Распознано", c.accentSoft, c.income)
        RawNotificationStatus.MANUALLY_HANDLED.name -> Triple("Вручную", c.accentSoft, c.income)
        RawNotificationStatus.UNPARSED.name -> if (hasSuggestion) {
            Triple("Подсказка", c.accentSoft, c.accent)
        } else {
            Triple("Требует действия", c.warnSoft, c.warnText)
        }
        RawNotificationStatus.DUPLICATE.name -> Triple("Дубликат", c.surface2, c.muted)
        else -> Triple(ignoreReasonLabel, c.surface2, c.muted)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = raw.appLabel.ifBlank { raw.packageName },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = DateFormatters.formatDateTime(raw.postTime),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeBg)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = badgeFg
                )
            }
        }

        // Structured summary for recognized notifications
        if ((raw.status == RawNotificationStatus.PARSED.name ||
                raw.status == RawNotificationStatus.MANUALLY_HANDLED.name) &&
            linkedTx != null
        ) {
            val (typeLabel, prefix, amountColor) = when (linkedTx.type) {
                TransactionType.INCOME.name -> Triple("Доход", "+", c.income)
                TransactionType.TRANSFER.name -> Triple("Перевод", "↔ ", c.transfer)
                else -> Triple("Расход", "−", c.text)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.surface)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = linkedTx.merchant?.takeIf { it.isNotBlank() } ?: typeLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted
                    )
                }
                Text(
                    text = "$prefix${CurrencyConverter.formatAmount(linkedTx.originalAmount, linkedTx.originalCurrency)}",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor,
                    maxLines = 1
                )
            }
        } else if (raw.status == RawNotificationStatus.IGNORED.name ||
            raw.status == RawNotificationStatus.DUPLICATE.name
        ) {
            Text(
                text = "Не записано как платёж (${statusLabel.lowercase()})",
                style = MaterialTheme.typography.labelSmall,
                color = c.muted
            )
        }

        // Collapsible raw notification text
        if (raw.title.isNotBlank() || raw.text.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showRawText = !showRawText }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (showRawText) "Скрыть исходный текст" else "Показать исходный текст",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted
                    )
                    Icon(
                        imageVector = if (showRawText) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = c.muted,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (showRawText) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surface)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (raw.title.isNotBlank()) {
                            Text(
                                text = raw.title,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = c.text
                            )
                        }
                        if (raw.text.isNotBlank()) {
                            Text(
                                text = raw.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.muted
                            )
                        }
                    }
                }
            }
        }

        if (raw.status == RawNotificationStatus.UNPARSED.name) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasSuggestion) {
                    val sign = if (raw.suggestedType == TransactionType.INCOME.name) "+" else "−"
                    val formatted = CurrencyConverter.formatAmount(raw.suggestedAmount!!, raw.suggestedCurrency!!)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.accent)
                            .clickable(onClick = onConfirmSuggestion)
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "Подтвердить $sign$formatted",
                            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                            fontWeight = FontWeight.SemiBold,
                            color = c.onAccent
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                            .clickable(onClick = onCreateTx)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "Изменить",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = c.text
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.accent)
                            .clickable(onClick = onCreateTx)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "В операцию",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = c.onAccent
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onToRule)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Правило",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.text
                    )
                }
                Text(
                    text = "Игнор",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.muted,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .clickable(onClick = onIgnore)
                )
            }
        } else if (raw.status == RawNotificationStatus.PARSED.name ||
            raw.status == RawNotificationStatus.MANUALLY_HANDLED.name
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onIgnoreParsed)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        "В игнор",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.expense
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onToRule)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Правило",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.text
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onRestoreUnparsed)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Вернуть в новые",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.text
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onToRule)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Правило",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.text
                    )
                }
            }
        }
    }
}
