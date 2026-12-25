@file:UseSerializers(BigDecimalSerializer::class)

package com.kopilochka.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kopilochka.app.domain.model.BigDecimalSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.math.BigDecimal

@Serializable
@Entity(
    tableName = "accounts",
    indices = [Index("packageName"), Index("deletedAt")]
)
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sourceType: String, // BANK, EXCHANGE, CASH
    val packageName: String? = null,
    val accountNumber: String? = null,
    val defaultCurrency: String,
    val trackBalance: Boolean,
    val currentBalance: BigDecimal = BigDecimal.ZERO,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "categories",
    indices = [Index("type"), Index("deletedAt")]
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // EXPENSE, INCOME, ANY, TRANSFER
    val iconKey: String,
    val colorHex: Long,
    val isSystem: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "category_rules",
    indices = [Index("categoryId"), Index("deletedAt")]
)
data class CategoryRuleEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val pattern: String,
    val isRegex: Boolean = false,
    val priority: Int = 100,
    val isEnabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "parser_rules",
    indices = [Index("packageName"), Index("action"), Index("deletedAt")]
)
data class ParserRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val packageName: String, // empty string = wildcard for any tracked app
    val action: String, // MATCH, IGNORE
    val transactionType: String, // EXPENSE, INCOME, TRANSFER, AUTO
    val regexPattern: String,
    val amountGroup: Int = 0,
    val currencyGroup: Int = 0,
    val fixedCurrency: String? = null,
    val signGroup: Int = 0,
    val balanceGroup: Int = 0,
    val accountNumberGroup: Int = 0,
    val noteGroup: Int = 0,
    val dateGroup: Int = 0,
    val dateFormat: String? = null,
    val priority: Int = 100,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "raw_notifications",
    indices = [
        Index("packageName"),
        Index("status"),
        Index("contentHash"),
        Index("postTime"),
        Index("deletedAt")
    ]
)
data class RawNotificationEntity(
    @PrimaryKey val id: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val contentHash: String,
    val status: String, // PARSED, UNPARSED, IGNORED, DUPLICATE, MANUALLY_HANDLED
    val matchedRuleId: String? = null,
    val transactionId: String? = null,
    val suggestedType: String? = null,
    val suggestedAmount: BigDecimal? = null,
    val suggestedCurrency: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "transactions",
    indices = [
        Index("timestamp"),
        Index("accountId"),
        Index("categoryId"),
        Index("type"),
        Index("linkedTransactionId"),
        Index("suggestedLinkTransactionId"),
        Index("deletedAt")
    ]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: String, // EXPENSE, INCOME, TRANSFER
    val originalAmount: BigDecimal,
    val originalCurrency: String,
    val rateToUsdt: BigDecimal,
    val usdtToUsd: BigDecimal,
    val usdtToRub: BigDecimal,
    val usdtToVnd: BigDecimal,
    val accountId: String,
    val categoryId: String,
    val merchant: String? = null,
    val note: String? = null,
    val timestamp: Long,
    val source: String, // NOTIFICATION, MANUAL
    val linkedTransactionId: String? = null,
    val suggestedLinkTransactionId: String? = null,
    val rawNotificationId: String? = null,
    val counterpartyAccount: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "counterparties",
    indices = [Index("accountNumber"), Index("deletedAt")]
)
data class CounterpartyEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val accountNumber: String? = null,
    val matchKeyword: String? = null,
    val defaultCategoryId: String? = null,
    val defaultType: String? = null, // EXPENSE, INCOME, TRANSFER, or null
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "transaction_rules",
    indices = [Index("priority"), Index("deletedAt")]
)
data class TransactionRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val textContains: String? = null,
    val counterpartyAccount: String? = null,
    val sourceAccountId: String? = null,
    val matchType: String? = null, // EXPENSE, INCOME, TRANSFER, or null
    val minAmount: BigDecimal? = null,
    val maxAmount: BigDecimal? = null,
    val currency: String? = null,
    val useRegex: Boolean = false,
    val actionIgnore: Boolean = false,
    val setMerchant: String? = null,
    val setCategoryId: String? = null,
    val setType: String? = null, // EXPENSE, INCOME, TRANSFER, or null
    val priority: Int = 50,
    val isEnabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

@Serializable
@Entity(tableName = "exchange_rates")
data class ExchangeRateEntity(
    @PrimaryKey val currencyCode: String,
    val usdtPerUnit: BigDecimal,
    val unitsPerUsdt: BigDecimal,
    val source: String,
    val updatedAt: Long
)
