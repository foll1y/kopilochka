package com.kopilochka.app.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.domain.model.RawNotificationStatus
import com.kopilochka.app.domain.model.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    val unparsedCount: Int = 0,
    val allCount: Int = 0,
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val ratesMap: Map<String, ExchangeRateEntity> = emptyMap()
)

@HiltViewModel
class InboxViewModel @Inject constructor(
    private val repository: KopilochkaRepository
) : ViewModel() {

    private val filter = MutableStateFlow(InboxFilter.UNPARSED)

    val uiState: StateFlow<InboxUiState> = combine(
        repository.observeRawNotifications(),
        repository.observeAccounts(),
        repository.observeCategories(),
        repository.observeRates(),
        filter
    ) { allRaw, accounts, categories, rates, activeFilter ->
        val filtered = when (activeFilter) {
            InboxFilter.UNPARSED -> allRaw.filter { it.status == RawNotificationStatus.UNPARSED.name }
            InboxFilter.ALL -> allRaw
            InboxFilter.PARSED -> allRaw.filter {
                it.status == RawNotificationStatus.PARSED.name ||
                    it.status == RawNotificationStatus.MANUALLY_HANDLED.name
            }
            InboxFilter.IGNORED -> allRaw.filter {
                it.status == RawNotificationStatus.IGNORED.name ||
                    it.status == RawNotificationStatus.DUPLICATE.name
            }
        }
        InboxUiState(
            filter = activeFilter,
            notifications = filtered,
            unparsedCount = allRaw.count { it.status == RawNotificationStatus.UNPARSED.name },
            allCount = allRaw.size,
            accounts = accounts,
            categories = categories,
            ratesMap = rates.associateBy { it.currencyCode.uppercase() }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = InboxUiState()
    )

    fun setFilter(newFilter: InboxFilter) {
        filter.value = newFilter
    }

    fun markIgnored(id: String) {
        viewModelScope.launch { repository.markRawNotificationIgnored(id) }
    }

    fun deleteNotification(id: String) {
        viewModelScope.launch { repository.deleteRawNotification(id) }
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
