package com.kopilochka.app.domain.parser

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class KnownPackagesTest {

    @Test
    fun `resolves LBank and Bybit regional package aliases`() {
        assertEquals(DefaultIds.ACC_LBANK, KnownPackages.groupIdForPackage("com.lbank.exchange"))
        assertEquals(DefaultIds.ACC_LBANK, KnownPackages.groupIdForPackage("com.superchains.lbank"))
        assertEquals(DefaultIds.ACC_BYBIT, KnownPackages.groupIdForPackage("com.bybit.global"))
        assertTrue(KnownPackages.matchesRulePackage(DefaultIds.PKG_LBANK, "com.lbank.exchange"))
        assertTrue(KnownPackages.matchesRulePackage(DefaultIds.PKG_LBANK, "com.superchains.lbank"))
    }

    @Test
    fun `built-in LBank rule matches notification from com_lbank_exchange`() {
        val engine = NotificationParserEngine()
        val rules = DatabaseSeeder.defaultParserRules(1_000L)
        val result = engine.parse(
            packageName = "com.lbank.exchange",
            title = "Deposit confirmed",
            text = "Deposit of 75 USDT credited.",
            rules = rules
        )
        assertTrue(result is ParseResult.Matched)
        result as ParseResult.Matched
        assertEquals(TransactionType.INCOME, result.type)
        assertEquals(0, BigDecimal("75").compareTo(result.amount))
        assertEquals("USDT", result.currency)
    }
}
