package com.kopilochka.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UuidGenerator
import com.kopilochka.app.domain.rules.RetroactiveMatch
import com.kopilochka.app.domain.rules.TransactionRuleEngine
import com.kopilochka.app.ui.theme.KopilochkaTheme
import com.kopilochka.app.ui.theme.TabularStyle

@Composable
fun SaveCounterpartyDialog(
    existing: CounterpartyEntity? = null,
    initialDisplayName: String = existing?.displayName.orEmpty(),
    initialAccountNumber: String = existing?.accountNumber.orEmpty(),
    initialMatchKeyword: String = existing?.matchKeyword.orEmpty(),
    initialCategoryId: String? = existing?.defaultCategoryId,
    initialDefaultType: String? = existing?.defaultType,
    initialNote: String = existing?.note.orEmpty(),
    categories: List<CategoryEntity>,
    allTransactions: List<TransactionEntity>,
    excludeTxId: String? = null,
    onDismiss: () -> Unit,
    onSave: (
        displayName: String,
        accountNumber: String?,
        matchKeyword: String?,
        defaultCategoryId: String?,
        defaultType: String?,
        note: String?,
        applyToPast: Boolean,
        matches: List<RetroactiveMatch>
    ) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val c = KopilochkaTheme.colors
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var accountNumber by remember { mutableStateOf(initialAccountNumber) }
    var matchKeyword by remember { mutableStateOf(initialMatchKeyword) }
    var selectedCategoryId by remember { mutableStateOf(initialCategoryId) }
    var selectedType by remember { mutableStateOf(initialDefaultType) }
    var note by remember { mutableStateOf(initialNote) }
    var applyToPast by remember { mutableStateOf(false) }

    val draftCounterparty = remember(displayName, accountNumber, matchKeyword, selectedCategoryId, selectedType) {
        val now = System.currentTimeMillis()
        CounterpartyEntity(
            id = existing?.id ?: "draft_${UuidGenerator.newId(now)}",
            displayName = displayName.trim(),
            accountNumber = MerchantCleaner.normalizeAccountNumber(accountNumber),
            matchKeyword = matchKeyword.trim().ifEmpty { null },
            defaultCategoryId = selectedCategoryId,
            defaultType = selectedType,
            note = note.trim().ifEmpty { null },
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
    }

    val matchingPast = remember(draftCounterparty, allTransactions, excludeTxId) {
        if (displayName.isBlank()) {
            emptyList()
        } else {
            TransactionRuleEngine.findRetroactiveMatchesForCounterparty(
                cp = draftCounterparty,
                transactions = allTransactions,
                excludeTxId = excludeTxId
            )
        }
    }

    val canSave = displayName.isNotBlank() &&
        (MerchantCleaner.normalizeAccountNumber(accountNumber) != null || matchKeyword.isNotBlank())

    val categoriesById = remember(categories) { categories.associateBy { it.id } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existing == null) "Запомнить контрагента" else "Контрагент",
                    color = c.text,
                    fontWeight = FontWeight.SemiBold
                )
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Удалить",
                            tint = c.expense
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Короткое название") },
                    placeholder = { Text("Например: Аренда, MoMo, Антон") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = accountNumber,
                    onValueChange = { accountNumber = it },
                    label = { Text("Номер счёта контрагента") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = matchKeyword,
                    onValueChange = { matchKeyword = it },
                    label = { Text("Или слово в тексте пуша") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Категория по умолчанию", style = MaterialTheme.typography.labelMedium, color = c.muted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SelectChip(
                        label = "Не менять",
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null }
                    )
                    categories.forEach { cat ->
                        SelectChip(
                            label = cat.name.substringBefore(" /"),
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id }
                        )
                    }
                }

                Text("Тип операции", style = MaterialTheme.typography.labelMedium, color = c.muted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        null to "Не менять",
                        TransactionType.EXPENSE.name to "Расход",
                        TransactionType.INCOME.name to "Доход",
                        TransactionType.TRANSFER.name to "Перевод"
                    ).forEach { (code, label) ->
                        SelectChip(
                            label = label,
                            selected = selectedType == code,
                            onClick = { selectedType = code }
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Заметка (необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (matchingPast.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.bg)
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
                            Checkbox(
                                checked = applyToPast,
                                onCheckedChange = { applyToPast = it }
                            )
                            Text(
                                text = "Применить к ${matchingPast.size} прошлым операциям",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = c.text
                            )
                        }
                        matchingPast.take(4).forEach { m ->
                            RetroactiveMatchPreviewLine(m, categoriesById)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                onClick = {
                    onSave(
                        displayName.trim(),
                        MerchantCleaner.normalizeAccountNumber(accountNumber),
                        matchKeyword.trim().ifEmpty { null },
                        selectedCategoryId,
                        selectedType,
                        note.trim().ifEmpty { null },
                        applyToPast && matchingPast.isNotEmpty(),
                        matchingPast
                    )
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = c.muted)
            }
        }
    )
}

@Composable
fun LearnFromEditDialog(
    counterpartyAccount: String?,
    suggestedKeyword: String?,
    useAccountMatch: Boolean,
    newMerchant: String?,
    newCategoryId: String?,
    newType: TransactionType?,
    categories: List<CategoryEntity>,
    matchingPast: List<RetroactiveMatch>,
    onConditionChange: (useAccount: Boolean, keyword: String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (applyToPast: Boolean) -> Unit
) {
    val c = KopilochkaTheme.colors
    var applyToPast by remember { mutableStateOf(false) }
    var keywordText by remember(suggestedKeyword) { mutableStateOf(suggestedKeyword.orEmpty()) }
    val categoriesById = remember(categories) { categories.associateBy { it.id } }

    val summaryLines = buildList {
        newMerchant?.let { add("Название → «$it»") }
        newCategoryId?.let { id ->
            val catName = categoriesById[id]?.name ?: id
            add("Категория → $catName")
        }
        newType?.let {
            val typeLabel = when (it) {
                TransactionType.EXPENSE -> "Расход"
                TransactionType.INCOME -> "Доход"
                TransactionType.TRANSFER -> "Перевод"
            }
            add("Тип → $typeLabel")
        }
    }

    val canConfirm = if (useAccountMatch) {
        !counterpartyAccount.isNullOrBlank()
    } else {
        keywordText.trim().length >= 2
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = {
            Text(
                text = "Применять ко всем похожим?",
                color = c.text,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (summaryLines.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.accentSoft)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        summaryLines.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = c.accent
                            )
                        }
                    }
                }

                if (!counterpartyAccount.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SelectChip(
                            label = "По счёту …${counterpartyAccount.takeLast(4)}",
                            selected = useAccountMatch,
                            onClick = { onConditionChange(true, keywordText) }
                        )
                        SelectChip(
                            label = "По тексту",
                            selected = !useAccountMatch,
                            onClick = { onConditionChange(false, keywordText) }
                        )
                    }
                }

                if (useAccountMatch && !counterpartyAccount.isNullOrBlank()) {
                    Text(
                        text = "Счёт контрагента: $counterpartyAccount",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted
                    )
                } else {
                    OutlinedTextField(
                        value = keywordText,
                        onValueChange = {
                            keywordText = it
                            onConditionChange(false, it)
                        },
                        label = { Text("Если текст содержит") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (matchingPast.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.bg)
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
                            Checkbox(
                                checked = applyToPast,
                                onCheckedChange = { applyToPast = it }
                            )
                            Text(
                                text = "Обновить ${matchingPast.size} прошлых операций",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = c.text
                            )
                        }
                        matchingPast.take(4).forEach { m ->
                            RetroactiveMatchPreviewLine(m, categoriesById)
                        }
                    }
                } else {
                    Text(
                        text = "Похожих прошлых операций не найдено — правило сработает для новых пушей.",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                onClick = { onConfirm(applyToPast && matchingPast.isNotEmpty()) }
            ) {
                Text("Сохранить правило")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Только эта", color = c.muted)
            }
        }
    )
}

@Composable
fun RetroactiveMatchPreviewLine(
    match: RetroactiveMatch,
    categoriesById: Map<String, CategoryEntity>
) {
    val c = KopilochkaTheme.colors
    val tx = match.transaction
    val dateStr = DateFormatters.formatDateTime(tx.timestamp).substringBefore(" ")
    val changeDesc = if (match.willDelete) {
        "${tx.merchant ?: "Операция"} → удалить"
    } else {
        val parts = buildList {
            if (match.newMerchant != null) {
                add("${tx.merchant ?: "—"} → ${match.newMerchant}")
            }
            if (match.newCategoryId != null) {
                add(categoriesById[match.newCategoryId]?.name?.substringBefore(" /") ?: "категория")
            }
            if (match.newType != null) {
                add(
                    when (match.newType) {
                        TransactionType.EXPENSE -> "Расход"
                        TransactionType.INCOME -> "Доход"
                        TransactionType.TRANSFER -> "Перевод"
                    }
                )
            }
        }
        parts.joinToString(" · ")
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$dateStr · $changeDesc",
            style = MaterialTheme.typography.labelSmall,
            color = if (match.willDelete) c.expense else c.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = CurrencyConverter.formatAmount(tx.originalAmount, tx.originalCurrency),
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
            color = c.text,
            maxLines = 1
        )
    }
}

@Composable
private fun SelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val c = KopilochkaTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) c.accent else c.bg)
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
