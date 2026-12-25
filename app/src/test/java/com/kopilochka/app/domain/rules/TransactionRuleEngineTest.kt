package com.kopilochka.app.domain.rules

import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity
import com.kopilochka.app.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class TransactionRuleEngineTest {

    private fun sampleInput(
        merchant: String? = "MoMo",
        note: String? = "MoMo CASHIN 0562137304",
        rawText: String = "VietinBank ND:MoMo CASHIN 0562137304",
        counterpartyAccount: String? = "0562137304",
        sourceAccountId: String = DefaultIds.ACC_VIETINBANK,
        type: TransactionType = TransactionType.EXPENSE,
        amount: BigDecimal = BigDecimal("150000"),
        currency: String = "VND"
    ) = TransactionRuleInput(
        rawText = rawText,
        merchant = merchant,
        note = note,
        counterpartyAccount = counterpartyAccount,
        accountCandidates = listOfNotNull(counterpartyAccount),
        sourceAccountId = sourceAccountId,
        type = type,
        amount = amount,
        currency = currency
    )

    private fun sampleTx(
        id: String,
        merchant: String = "MoMo",
        note: String = "MoMo CASHIN 0562137304",
        categoryId: String = DefaultIds.CAT_UNCATEGORIZED,
        type: String = TransactionType.EXPENSE.name,
        amount: String = "150000",
        cpAccount: String? = "0562137304"
    ) = TransactionEntity(
        id = id,
        type = type,
        originalAmount = BigDecimal(amount),
        originalCurrency = "VND",
        rateToUsdt = BigDecimal("0.000038"),
        usdtToUsd = BigDecimal.ONE,
        usdtToRub = BigDecimal("83.5"),
        usdtToVnd = BigDecimal("26000"),
        accountId = DefaultIds.ACC_VIETINBANK,
        categoryId = categoryId,
        merchant = merchant,
        note = note,
        timestamp = 1_766_174_520_000L,
        source = "NOTIFICATION",
        counterpartyAccount = cpAccount,
        createdAt = 1_766_174_520_000L,
        updatedAt = 1_766_174_520_000L
    )

    @Test
    fun `respects precedence ignore rule over normal rule over counterparty account over keyword`() {
        val cpKeyword = CounterpartyEntity(
            id = "cp-kw",
            displayName = "Кошелёк",
            matchKeyword = "MoMo",
            defaultCategoryId = DefaultIds.CAT_MOMO,
            createdAt = 1L,
            updatedAt = 1L
        )
        val cpAccount = CounterpartyEntity(
            id = "cp-acc",
            displayName = "Аренда",
            accountNumber = "0562137304",
            defaultCategoryId = DefaultIds.CAT_HOUSING,
            createdAt = 1L,
            updatedAt = 1L
        )
        val evalCp = TransactionRuleEngine.evaluate(
            input = sampleInput(),
            rules = emptyList(),
            counterparties = listOf(cpKeyword, cpAccount)
        )
        assertEquals("Аренда", evalCp.merchant)
        assertEquals(DefaultIds.CAT_HOUSING, evalCp.categoryId)

        val overrideRule = TransactionRuleEntity(
            id = "rule-1",
            name = "Override",
            textContains = "MoMo",
            setMerchant = "Личный MoMo",
            setCategoryId = DefaultIds.CAT_OTHER_EXPENSE,
            priority = 20,
            createdAt = 1L,
            updatedAt = 1L
        )
        val evalRule = TransactionRuleEngine.evaluate(
            input = sampleInput(),
            rules = listOf(overrideRule),
            counterparties = listOf(cpKeyword, cpAccount)
        )
        assertEquals("Личный MoMo", evalRule.merchant)
        assertEquals(DefaultIds.CAT_OTHER_EXPENSE, evalRule.categoryId)

        val ignoreRule = TransactionRuleEntity(
            id = "rule-ign",
            name = "Ignore",
            counterpartyAccount = "0562137304",
            actionIgnore = true,
            priority = 10,
            createdAt = 1L,
            updatedAt = 1L
        )
        val evalIgnore = TransactionRuleEngine.evaluate(
            input = sampleInput(),
            rules = listOf(overrideRule, ignoreRule),
            counterparties = listOf(cpAccount)
        )
        assertEquals("rule-ign", evalIgnore.ignoredByRuleId)
    }

    @Test
    fun `matches composite non-regex conditions with AND semantics`() {
        val rule = TransactionRuleEntity(
            id = "r-comp",
            name = "Composite",
            textContains = "momo",
            counterpartyAccount = "0562137304",
            sourceAccountId = DefaultIds.ACC_VIETINBANK,
            matchType = "EXPENSE",
            minAmount = BigDecimal("100000"),
            maxAmount = BigDecimal("200000"),
            currency = "VND",
            setCategoryId = DefaultIds.CAT_MOMO,
            createdAt = 1L,
            updatedAt = 1L
        )
        assertTrue(TransactionRuleEngine.matchesRule(rule, sampleInput()))
        assertFalse(TransactionRuleEngine.matchesRule(rule, sampleInput(amount = BigDecimal("50000"))))
        assertFalse(TransactionRuleEngine.matchesRule(rule, sampleInput(currency = "USD")))
        assertFalse(TransactionRuleEngine.matchesRule(rule, sampleInput(type = TransactionType.INCOME)))
        assertFalse(TransactionRuleEngine.matchesRule(rule, sampleInput(sourceAccountId = DefaultIds.ACC_CASH_VND)))
    }

    @Test
    fun `handles invalid regex safely and ignores empty rule`() {
        val badRegex = TransactionRuleEntity(
            id = "r-bad",
            name = "Bad",
            textContains = "[unclosed",
            useRegex = true,
            actionIgnore = true,
            createdAt = 1L,
            updatedAt = 1L
        )
        assertFalse(TransactionRuleEngine.matchesRule(badRegex, sampleInput()))

        val emptyRule = TransactionRuleEntity(
            id = "r-empty",
            name = "Empty",
            actionIgnore = true,
            createdAt = 1L,
            updatedAt = 1L
        )
        assertFalse(TransactionRuleEngine.matchesRule(emptyRule, sampleInput()))
    }

    @Test
    fun `findRetroactiveMatches skips excluded and already matching transactions`() {
        val txs = listOf(
            sampleTx("tx-excluded", merchant = "MoMo", categoryId = DefaultIds.CAT_UNCATEGORIZED),
            sampleTx("tx-already", merchant = "Аренда", categoryId = DefaultIds.CAT_HOUSING),
            sampleTx("tx-needs-update", merchant = "VietinBank", categoryId = DefaultIds.CAT_UNCATEGORIZED)
        )
        val cp = CounterpartyEntity(
            id = "cp-1",
            displayName = "Аренда",
            accountNumber = "0562137304",
            defaultCategoryId = DefaultIds.CAT_HOUSING,
            createdAt = 1L,
            updatedAt = 1L
        )
        val cpMatches = TransactionRuleEngine.findRetroactiveMatchesForCounterparty(cp, txs, excludeTxId = "tx-excluded")
        assertEquals(1, cpMatches.size)
        assertEquals("tx-needs-update", cpMatches.first().transaction.id)
        assertEquals("Аренда", cpMatches.first().newMerchant)
        assertEquals(DefaultIds.CAT_HOUSING, cpMatches.first().newCategoryId)
        assertNull(cpMatches.first().newType)

        val ignoreRule = TransactionRuleEntity(
            id = "r-ign",
            name = "Ignore",
            textContains = "CASHIN",
            actionIgnore = true,
            createdAt = 1L,
            updatedAt = 1L
        )
        val ruleMatches = TransactionRuleEngine.findRetroactiveMatchesForRule(ignoreRule, txs, excludeTxId = "tx-excluded")
        assertEquals(2, ruleMatches.size)
        assertTrue(ruleMatches.all { it.willDelete })
    }
}
