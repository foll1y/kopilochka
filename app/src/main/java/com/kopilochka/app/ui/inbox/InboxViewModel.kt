package com.kopilochka.app.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.domain.merchant.MerchantCleaner
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.parser.KnownPackages
import com.kopilochka.app.domain.parser.ParserRuleSynthesizer
import com.kopilochka.app.service.NotificationProcessor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

enum class InboxFilter(val label: String) {
    UNPARSED("Новые"),
    ALL("Все"),
    PARSED("Готово"),
    IGNORED("Игнор")
}

data class InboxUiState(
    val filter: InboxFilter = InboxFilter.UNPARSED,
    val notifications: List<RawNotificationEntity> = emptyList(),
    val transactionsById: Map<String, TransactionEntity> = emptyMap(),
    val unparsedCount: Int = 0,
    val allCount: Int = 0,
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val ratesMap: Map<String, ExchangeRateEntity> = emptyMap(),
    val isReparsing: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class InboxViewModel @Inject constructor(
    private val repository: KopilochkaRepository,
    private val notificationProcessor: NotificationProcessor
) : ViewModel() {

    private val filter = MutableStateFlow(InboxFilter.UNPARSED)
    private val isReparsing = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val dataFlow = combine(
        repository.observeRawNotifications(),
        repository.observeAccounts(),
        repository.observeCategories(),
        repository.observeRates(),
        repository.observeTransactions()
    ) { allRaw, accounts, categories, rates, txs ->
        InboxDataBundle(
            allRaw = allRaw,
            accounts = accounts,
            categories = categories,
            ratesMap = rates.associateBy { it.currencyCode.uppercase() },
            transactionsById = txs.associateBy { it.id }
        )
    }

    val uiState: StateFlow<InboxUiState> = combine(
        dataFlow,
        filter,
        isReparsing,
        statusMessage
    ) { bundle, activeFilter, reparsing, msg ->
        val filtered = when (activeFilter) {
            InboxFilter.UNPARSED -> bundle.allRaw.filter { it.status == RawNotificationStatus.UNPARSED.name }
            InboxFilter.ALL -> bundle.allRaw
            InboxFilter.PARSED -> bundle.allRaw.filter {
                it.status == RawNotificationStatus.PARSED.name ||
                    it.status == RawNotificationStatus.MANUALLY_HANDLED.name
            }
            InboxFilter.IGNORED -> bundle.allRaw.filter {
                it.status == RawNotificationStatus.IGNORED.name ||
                    it.status == RawNotificationStatus.DUPLICATE.name
            }
        }
        InboxUiState(
            filter = activeFilter,
            notifications = filtered,
            transactionsById = bundle.transactionsById,
            unparsedCount = bundle.allRaw.count { it.status == RawNotificationStatus.UNPARSED.name },
            allCount = bundle.allRaw.size,
            accounts = bundle.accounts,
            categories = bundle.categories,
            ratesMap = bundle.ratesMap,
            isReparsing = reparsing,
            statusMessage = msg
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = InboxUiState()
    )

    private data class InboxDataBundle(
        val allRaw: List<RawNotificationEntity>,
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val ratesMap: Map<String, ExchangeRateEntity>,
        val transactionsById: Map<String, TransactionEntity>
    )

    fun setFilter(newFilter: InboxFilter) {
        filter.value = newFilter
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun markIgnored(id: String) {
        viewModelScope.launch { repository.markRawNotificationIgnored(id) }
    }

    fun ignoreParsedNotification(raw: RawNotificationEntity, createIgnoreRule: Boolean) {
        viewModelScope.launch {
            val rule = if (createIgnoreRule) {
                ParserRuleSynthesizer.synthesizeIgnoreRule(
                    packageName = raw.packageName,
                    appLabel = raw.appLabel,
                    title = raw.title,
                    text = raw.text
                )
            } else {
                null
            }
            val deletedTx = repository.ignoreRawNotification(
                id = raw.id,
                deleteLinkedTransaction = true,
                ignoreRule = rule
            )
            statusMessage.value = when {
                deletedTx && rule != null -> "В игноре, операция удалена, добавлено правило игнора"
                deletedTx -> "Уведомление в игноре, связанная операция удалена"
                rule != null -> "Уведомление в игноре, добавлено правило игнора"
                else -> "Уведомление отправлено в игнор"
            }
        }
    }

    fun restoreToUnparsed(id: String) {
        viewModelScope.launch {
            repository.restoreRawNotificationToUnparsed(id)
            statusMessage.value = "Возвращено в «Новые» — можно нажать «Перепроверить»"
        }
    }

    fun deleteNotification(id: String) {
        viewModelScope.launch { repository.deleteRawNotification(id) }
    }

    fun reparseUnparsed() {
        if (isReparsing.value) return
        viewModelScope.launch {
            isReparsing.value = true
            val summary = notificationProcessor.reparseUnparsedNotifications(allowNetworkRateLookup = false)
            statusMessage.value = if (summary.totalChecked == 0) {
                "Нераспознанных пушей нет"
            } else {
                "Проверено ${summary.totalChecked}: распознано ${summary.newlyParsed}, подсказок ${summary.newlySuggested}, игнор ${summary.newlyIgnored}"
            }
            isReparsing.value = false
        }
    }

    fun confirmSuggestion(raw: RawNotificationEntity) {
        val amount = raw.suggestedAmount ?: return
        val currency = raw.suggestedCurrency ?: return
        val type = raw.suggestedType?.let { runCatching { TransactionType.valueOf(it) }.getOrNull() }
            ?: TransactionType.EXPENSE
        val accounts = uiState.value.accounts
        val groupId = KnownPackages.groupIdForPackage(raw.packageName)
        val account = accounts.firstOrNull { it.packageName.equals(raw.packageName, true) }
            ?: groupId?.let { gid -> accounts.firstOrNull { it.id == gid } }
            ?: accounts.firstOrNull { it.id == DefaultIds.ACC_CASH_VND }
            ?: return
        val cleaned = MerchantCleaner.analyze(
            rawNote = null,
            rawTitle = raw.title,
            rawText = raw.text,
            ownAccountNumber = account.accountNumber,
            fallbackAccountName = raw.appLabel.ifBlank { account.name }
        )
        val learnedRule = ParserRuleSynthesizer.synthesize(
            packageName = raw.packageName,
            appLabel = raw.appLabel,
            title = raw.title,
            text = raw.text,
            type = type,
            amount = amount,
            currency = currency
        )
        viewModelScope.launch {
            repository.saveTransaction(
                existingId = null,
                type = type,
                amount = amount,
                currency = currency,
                accountId = account.id,
                categoryId = if (type == TransactionType.INCOME && account.sourceType == "EXCHANGE") {
                    DefaultIds.CAT_DEPOSIT
                } else {
                    DefaultIds.CAT_UNCATEGORIZED
                },
                note = raw.text.take(140),
                merchant = cleaned.merchant,
                timestamp = raw.postTime,
                rawNotificationId = raw.id,
                learnParserRule = learnedRule,
                counterpartyAccount = cleaned.counterpartyAccount
            )
            statusMessage.value = if (learnedRule != null) {
                "Сохранено и выучено правило «${learnedRule.name}»"
            } else {
                "Операция сохранена"
            }
        }
    }

    fun learnParserRule(rule: ParserRuleEntity) {
        viewModelScope.launch {
            repository.upsertParserRule(rule)
            statusMessage.value = "Выучено автоправило «${rule.name}»"
        }
    }

    fun createTransactionFromRaw(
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
    ) {
        viewModelScope.launch {
            repository.saveTransaction(
                existingId = existingId,
                type = type,
                amount = amount,
                currency = currency,
                accountId = accountId,
                categoryId = categoryId,
                note = note,
                merchant = merchant,
                timestamp = timestamp,
                rawNotificationId = rawNotificationId,
                createAutoRulePattern = autoRulePattern
            )
        }
    }
}
