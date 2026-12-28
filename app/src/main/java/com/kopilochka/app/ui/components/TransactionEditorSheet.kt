package com.kopilochka.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.unit.sp
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.TransactionSource
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.parser.AmountParser
import com.kopilochka.app.domain.parser.ParserRuleSynthesizer
import com.kopilochka.app.domain.rules.RetroactiveMatch
import com.kopilochka.app.ui.theme.KopilochkaTheme
import com.kopilochka.app.ui.theme.TabularStyle
import java.math.BigDecimal

data class TransactionEditorInitial(
    val existingId: String? = null,
    val type: TransactionType = TransactionType.EXPENSE,
    val amount: String = "",
    val currency: String = "VND",
    val accountId: String = DefaultIds.ACC_CASH_VND,
    val categoryId: String = DefaultIds.CAT_UNCATEGORIZED,
    val note: String = "",
    val merchant: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val source: String = TransactionSource.MANUAL.name,
    val rawNotificationId: String? = null,
    val rawNotificationPackage: String? = null,
    val rawNotificationTitle: String? = null,
    val rawNotificationText: String? = null,
    val rawNotificationAppLabel: String? = null,
    val counterpartyAccount: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditorSheet(
    initial: TransactionEditorInitial,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    ratesMap: Map<String, ExchangeRateEntity> = emptyMap(),
    counterparties: List<CounterpartyEntity> = emptyList(),
    allTransactions: List<TransactionEntity> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        type: TransactionType,
        amount: BigDecimal,
        currency: String,
        accountId: String,
        categoryId: String,
        note: String?,
        merchant: String?,
        timestamp: Long,
        rawNotificationId: String?,
        autoRulePattern: String?
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onLearnParserRule: ((ParserRuleEntity) -> Unit)? = null,
    onSaveCounterparty: ((
        existing: CounterpartyEntity?,
        displayName: String,
        accountNumber: String?,
        matchKeyword: String?,
        defaultCategoryId: String?,
        defaultType: String?,
        note: String?,
        applyToPast: Boolean,
        matches: List<RetroactiveMatch>
    ) -> Unit)? = null
) {
    val c = KopilochkaTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val quickCurrencies = listOf("VND", "USDT", "USD", "RUB", "BTC", "ETH", "SOL", "TON")

    var txType by remember { mutableStateOf(initial.type) }
    var amountText by remember { mutableStateOf(initial.amount) }
    var currencyText by remember { mutableStateOf(initial.currency.uppercase()) }
    var selectedAccountId by remember {
        mutableStateOf(
            accounts.firstOrNull { it.id == initial.accountId }?.id
                ?: accounts.firstOrNull()?.id
                ?: DefaultIds.ACC_CASH_VND
        )
    }
    var selectedCategoryId by remember {
        mutableStateOf(
            categories.firstOrNull { it.id == initial.categoryId }?.id
                ?: categories.firstOrNull { it.type == "EXPENSE" }?.id
                ?: DefaultIds.CAT_UNCATEGORIZED
        )
    }
    var noteText by remember { mutableStateOf(initial.note) }
    var merchantText by remember { mutableStateOf(initial.merchant) }
    var showNoteFields by remember { mutableStateOf(initial.existingId != null || initial.note.isNotBlank()) }
    var showAllCategories by remember { mutableStateOf(false) }
    var showCounterpartyDialog by remember { mutableStateOf(false) }
    val canLearnParserRule = onLearnParserRule != null &&
        initial.existingId == null &&
        !initial.rawNotificationPackage.isNullOrBlank() &&
        !initial.rawNotificationText.isNullOrBlank()
    var learnParserRuleChecked by remember { mutableStateOf(canLearnParserRule) }
    var amountError by remember { mutableStateOf<String?>(null) }

    val selectedAccount = remember(accounts, selectedAccountId) {
        accounts.firstOrNull { it.id == selectedAccountId }
    }
    val detectedCounterpartyAcc = remember(initial.counterpartyAccount, initial.note, initial.merchant, selectedAccount) {
        MerchantCleaner.normalizeAccountNumber(initial.counterpartyAccount)
            ?: MerchantCleaner.extractCounterpartyAccount(
                note = initial.note,
                merchant = initial.merchant,
                ownAccountNumber = selectedAccount?.accountNumber
            )
    }
    val savedCounterparty = remember(counterparties, detectedCounterpartyAcc) {
        detectedCounterpartyAcc?.let { acc ->
            counterparties.firstOrNull {
                MerchantCleaner.normalizeAccountNumber(it.accountNumber) == acc
            }
        }
    }

    val parsedAmount = remember(amountText) { AmountParser.parse(amountText) ?: BigDecimal.ZERO }
    val liveConverted = remember(parsedAmount, currencyText, ratesMap) {
        val snap = CurrencyConverter.snapshotFromMap(currencyText, ratesMap)
        CurrencyConverter.convert(parsedAmount, currencyText, snap)
    }
    val secondaryCurrencies = remember(currencyText) {
        when (currencyText.uppercase()) {
            "VND" -> listOf(DisplayCurrency.USD, DisplayCurrency.RUB)
            "RUB" -> listOf(DisplayCurrency.USD, DisplayCurrency.VND)
            else -> listOf(DisplayCurrency.VND, DisplayCurrency.RUB)
        }
    }

    val recentAccountOrder = remember(allTransactions) {
        allTransactions.asSequence().map { it.accountId }.distinct().withIndex().associate { it.value to it.index }
    }
    val recentCategoryOrder = remember(allTransactions) {
        allTransactions.asSequence().map { it.categoryId }.distinct().withIndex().associate { it.value to it.index }
    }
    val orderedAccounts = remember(accounts, recentAccountOrder, selectedAccountId) {
        accounts.sortedWith(
            compareBy<AccountEntity> { it.id != selectedAccountId }
                .thenBy { recentAccountOrder[it.id] ?: Int.MAX_VALUE }
                .thenBy { it.sortOrder }
        )
    }
    var showAllAccounts by remember { mutableStateOf(false) }
    val visibleAccounts = if (showAllAccounts || orderedAccounts.size <= 4) orderedAccounts else orderedAccounts.take(4)

    val filteredCategories = remember(categories, txType, recentCategoryOrder, selectedCategoryId) {
        categories.filter { cat ->
            when (txType) {
                TransactionType.TRANSFER -> cat.type == "TRANSFER" || cat.type == "ANY"
                TransactionType.EXPENSE -> cat.type == "EXPENSE" || cat.type == "ANY"
                TransactionType.INCOME -> cat.type == "INCOME" || cat.type == "ANY"
            }
        }.sortedWith(
            compareBy<CategoryEntity> { it.id != selectedCategoryId }
                .thenBy { recentCategoryOrder[it.id] ?: Int.MAX_VALUE }
                .thenBy { it.sortOrder }
        )
    }
    val visibleCategories = if (showAllCategories) filteredCategories else filteredCategories.take(8)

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
            // Top pill switcher + close/delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val types = listOf(
                        TransactionType.EXPENSE to "Расход",
                        TransactionType.INCOME to "Доход",
                        TransactionType.TRANSFER to "Перевод"
                    )
                    types.forEach { (type, label) ->
                        val active = txType == type
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) c.accent else Color.Transparent)
                                .clickable {
                                    txType = type
                                    if (type == TransactionType.TRANSFER) {
                                        selectedCategoryId = DefaultIds.CAT_TRANSFER
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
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

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (initial.existingId != null && onDelete != null) {
                        IconButton(
                            onClick = {
                                onDelete(initial.existingId)
                                onDismiss()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Удалить",
                                tint = c.expense,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(c.surface)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Закрыть",
                            tint = c.muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Giant centered calculator amount + live 2-currency readout
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val formattedMain = if (amountText.isBlank()) {
                    "0"
                } else {
                    val parts = amountText.split('.')
                    val intFormatted = parts[0].ifEmpty { "0" }
                        .reversed().chunked(3).joinToString(" ").reversed()
                    if (parts.size > 1) "$intFormatted.${parts[1]}" else intFormatted
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formattedMain,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (amountError != null) c.expense else c.text,
                        style = TabularStyle,
                        maxLines = 1
                    )
                    Text(
                        text = currencyText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.accent,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                if (amountError != null) {
                    Text(
                        text = amountError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.expense
                    )
                } else {
                    val convStr = secondaryCurrencies.joinToString("  ·  ") { cur ->
                        CurrencyConverter.formatDisplayCurrency(liveConverted.get(cur), cur)
                    }
                    Text(
                        text = "≈ $convStr",
                        style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                        color = c.muted
                    )
                }
            }

            // Quick currency pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            ) {
                quickCurrencies.forEach { code ->
                    val active = currencyText == code
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) c.accentSoft else c.surface)
                            .border(1.dp, if (active) c.accent else Color.Transparent, RoundedCornerShape(999.dp))
                            .clickable { currencyText = code }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (active) c.accent else c.muted
                        )
                    }
                }
            }

            // Account chips strip (recent first, expand if more)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                visibleAccounts.forEach { acc ->
                    val active = selectedAccountId == acc.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) c.surface2 else Color.Transparent)
                            .border(1.dp, if (active) c.accent else c.divider, RoundedCornerShape(999.dp))
                            .clickable {
                                selectedAccountId = acc.id
                                if (initial.existingId == null) {
                                    currencyText = acc.defaultCurrency
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = acc.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) c.text else c.muted
                        )
                    }
                }
                if (orderedAccounts.size > 4) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, c.divider, RoundedCornerShape(999.dp))
                            .clickable { showAllAccounts = !showAllAccounts }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (showAllAccounts) "Свернуть" else "Ещё (${orderedAccounts.size - 4})",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.muted
                        )
                    }
                }
            }

            // Compact 4-column category grid (2 rows by default)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                visibleCategories.chunked(4).forEach { rowCats ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowCats.forEach { cat ->
                            val active = selectedCategoryId == cat.id
                            val catColor = Color(cat.colorHex)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) catColor.copy(alpha = 0.18f) else c.surface)
                                    .border(
                                        1.dp,
                                        if (active) catColor else Color.Transparent,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { selectedCategoryId = cat.id }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = CategoryIcons.resolve(cat.iconKey),
                                    contentDescription = null,
                                    tint = catColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = cat.name.substringBefore(" /"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) c.text else c.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        repeat(4 - rowCats.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                if (filteredCategories.size > 8) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showAllCategories = !showAllCategories }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showAllCategories) "Скрыть лишние" else "Все категории (${filteredCategories.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted
                        )
                        Icon(
                            imageVector = if (showAllCategories) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = c.muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (onSaveCounterparty != null && (detectedCounterpartyAcc != null || initial.existingId != null)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.surface)
                        .border(1.dp, c.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (detectedCounterpartyAcc != null) {
                                "Счёт контрагента"
                            } else {
                                "Контрагент"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted
                        )
                        if (detectedCounterpartyAcc != null) {
                            Text(
                                text = detectedCounterpartyAcc,
                                style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                                fontWeight = FontWeight.Medium,
                                color = c.text
                            )
                        }
                        if (savedCounterparty != null) {
                            Text(
                                text = "Сохранён: ${savedCounterparty.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.accent
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.accentSoft)
                            .clickable { showCounterpartyDialog = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (savedCounterparty != null) "Изменить" else "Запомнить счёт",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = c.accent
                        )
                    }
                }
            }

            if (canLearnParserRule) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.accentSoft)
                        .clickable { learnParserRuleChecked = !learnParserRuleChecked }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Checkbox(
                        checked = learnParserRuleChecked,
                        onCheckedChange = { learnParserRuleChecked = it }
                    )
                    Text(
                        text = "Запоминать похожие пуши от ${initial.rawNotificationAppLabel?.ifBlank { initial.rawNotificationPackage } ?: initial.rawNotificationPackage} автоматически?",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.text
                    )
                }
            }

            // Expandable name & note fields
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showNoteFields = !showNoteFields }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (noteText.isBlank() && merchantText.isBlank()) "Добавить название или заметку" else "Название и исходный текст",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.muted
                )
                Icon(
                    imageVector = if (showNoteFields) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = c.muted,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (showNoteFields) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = merchantText,
                        onValueChange = { merchantText = it },
                        label = { Text("Название") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Заметка / исходный текст пуша") },
                        minLines = 1,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Custom 3x4 Numeric Keypad
            val keypadRows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf(".", "0", "del")
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                keypadRows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        row.forEach { key ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.surface)
                                    .clickable {
                                        amountError = null
                                        amountText = when (key) {
                                            "del" -> amountText.dropLast(1)
                                            "." -> if (amountText.contains('.')) amountText else "${amountText.ifEmpty { "0" }}."
                                            else -> when {
                                                amountText == "0" -> key
                                                amountText.length < 12 -> amountText + key
                                                else -> amountText
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (key == "del") {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Backspace,
                                        contentDescription = "Удалить цифру",
                                        tint = c.text,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    Text(
                                        text = key,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.text,
                                        style = TabularStyle
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val amount = AmountParser.parse(amountText)
                    if (amount == null || amount <= BigDecimal.ZERO) {
                        amountError = "Введите сумму больше 0"
                        return@Button
                    }
                    onSave(
                        initial.existingId,
                        txType,
                        amount,
                        currencyText.uppercase(),
                        selectedAccountId,
                        selectedCategoryId,
                        noteText.ifBlank { null },
                        merchantText.ifBlank { null },
                        initial.timestamp,
                        initial.rawNotificationId,
                        null
                    )
                    val learnCb = onLearnParserRule
                    if (canLearnParserRule && learnParserRuleChecked && learnCb != null) {
                        val learned = ParserRuleSynthesizer.synthesize(
                            packageName = initial.rawNotificationPackage!!,
                            appLabel = initial.rawNotificationAppLabel.orEmpty(),
                            title = initial.rawNotificationTitle.orEmpty(),
                            text = initial.rawNotificationText!!,
                            type = txType,
                            amount = amount,
                            currency = currencyText.uppercase()
                        )
                        if (learned != null) learnCb(learned)
                    }
                    onDismiss()
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.accent,
                    contentColor = c.onAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Сохранить операцию", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showCounterpartyDialog && onSaveCounterparty != null) {
        val suggestedName = savedCounterparty?.displayName
            ?: MerchantCleaner.suggestMatchKeyword(merchantText, noteText, selectedAccount?.name)
            ?: merchantText
        val suggestedKeyword = savedCounterparty?.matchKeyword
            ?: if (detectedCounterpartyAcc == null) {
                MerchantCleaner.suggestMatchKeyword(merchantText, noteText, selectedAccount?.name).orEmpty()
            } else {
                ""
            }
        SaveCounterpartyDialog(
            existing = savedCounterparty,
            initialDisplayName = suggestedName,
            initialAccountNumber = savedCounterparty?.accountNumber ?: detectedCounterpartyAcc.orEmpty(),
            initialMatchKeyword = suggestedKeyword,
            initialCategoryId = savedCounterparty?.defaultCategoryId
                ?: selectedCategoryId.takeIf { it != DefaultIds.CAT_UNCATEGORIZED },
            initialDefaultType = savedCounterparty?.defaultType ?: txType.name,
            initialNote = savedCounterparty?.note.orEmpty(),
            categories = categories,
            allTransactions = allTransactions,
            excludeTxId = initial.existingId,
            onDismiss = { showCounterpartyDialog = false },
            onSave = { name, accNum, kw, catId, defType, cpNote, applyToPast, matches ->
                onSaveCounterparty(
                    savedCounterparty,
                    name,
                    accNum,
                    kw,
                    catId,
                    defType,
                    cpNote,
                    applyToPast,
                    matches
                )
                merchantText = name
                if (catId != null) selectedCategoryId = catId
                defType?.let { runCatching { TransactionType.valueOf(it) }.getOrNull() }?.let { txType = it }
                showCounterpartyDialog = false
            }
        )
    }
}
