package com.kopilochka.app.domain.category

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.domain.model.AccountSourceType
import com.kopilochka.app.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryAutoMatcherTest {

    private val matcher = CategoryAutoMatcher()
    private val rules = DatabaseSeeder.defaultCategoryRules(now = 1_000L)

    @Test
    fun `matches MoMo CASHIN and Grab and WinMart rules`() {
        assertEquals(
            DefaultIds.CAT_MOMO,
            matcher.matchCategoryId("MoMo CASHIN 0562137304", rules, AccountSourceType.BANK, TransactionType.EXPENSE)
        )
        assertEquals(
            DefaultIds.CAT_TRANSPORT,
            matcher.matchCategoryId("Payment to GrabFood VN", rules, AccountSourceType.BANK, TransactionType.EXPENSE)
        )
        assertEquals(
            DefaultIds.CAT_GROCERIES,
            matcher.matchCategoryId("Circle K District 1", rules, AccountSourceType.BANK, TransactionType.EXPENSE)
        )
    }

    @Test
    fun `uses deposit category fallback for exchange income`() {
        assertEquals(
            DefaultIds.CAT_DEPOSIT,
            matcher.matchCategoryId("Deposit 100 USDT", rules, AccountSourceType.EXCHANGE, TransactionType.INCOME)
        )
    }

    @Test
    fun `falls back to uncategorized and transfer appropriately`() {
        assertEquals(
            DefaultIds.CAT_UNCATEGORIZED,
            matcher.matchCategoryId("140D61220R6Q9K5H", rules, AccountSourceType.BANK, TransactionType.INCOME)
        )
        assertEquals(
            DefaultIds.CAT_TRANSFER,
            matcher.matchCategoryId("P2P swap", rules, AccountSourceType.EXCHANGE, TransactionType.TRANSFER)
        )
    }
}
