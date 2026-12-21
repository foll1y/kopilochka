package com.kopilochka.app.domain.parser

import com.kopilochka.app.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ParserRuleSynthesizerTest {

    @Test
    fun `synthesizes rule that matches original and new amount notifications`() {
        val rule = ParserRuleSynthesizer.synthesize(
            packageName = "com.custom.wallet",
            appLabel = "CustomPay",
            title = "Receipt",
            text = "Merchant checkout 64,500 VND settled.",
            type = TransactionType.EXPENSE,
            amount = BigDecimal("64500"),
            currency = "VND"
        )
        assertNotNull(rule)

        val engine = NotificationParserEngine()
        val originalCheck = engine.parse(
            packageName = "com.custom.wallet",
            title = "Receipt",
            text = "Merchant checkout 64,500 VND settled.",
            rules = listOf(rule!!),
            useHeuristicFallback = false
        )
        assertTrue("Expected Matched for original, got $originalCheck", originalCheck is ParseResult.Matched)
        originalCheck as ParseResult.Matched
        assertEquals(0, BigDecimal("64500").compareTo(originalCheck.amount))
        assertEquals("VND", originalCheck.currency)
        assertEquals(TransactionType.EXPENSE, originalCheck.type)

        val newCheck = engine.parse(
            packageName = "com.custom.wallet",
            title = "Receipt",
            text = "Merchant checkout 120.50 USDT settled.",
            rules = listOf(rule),
            useHeuristicFallback = false
        )
        assertTrue("Expected Matched for variant, got $newCheck", newCheck is ParseResult.Matched)
        newCheck as ParseResult.Matched
        assertEquals(0, BigDecimal("120.50").compareTo(newCheck.amount))
        assertEquals("USDT", newCheck.currency)
        assertEquals(TransactionType.EXPENSE, newCheck.type)
    }

    @Test
    fun `synthesizes ignore rule that matches similar notifications without matching unrelated payments`() {
        val ignoreRule = ParserRuleSynthesizer.synthesizeIgnoreRule(
            packageName = com.kopilochka.app.data.local.DefaultIds.PKG_BYBIT,
            appLabel = "Bybit",
            title = "[Bybit Card] Your USDT Auto Cashback is successfully redeemed!",
            text = "Your 213 Reward Points have successfully redeemed into ~0.4260 USDT in USDT on 2026-12-21."
        )
        assertNotNull(ignoreRule)
        ignoreRule!!
        assertEquals(com.kopilochka.app.domain.model.ParserRuleAction.IGNORE.name, ignoreRule.action)
        assertEquals(4, ignoreRule.priority)

        val engine = NotificationParserEngine()
        val combinedRules = listOf(ignoreRule) + com.kopilochka.app.data.local.DatabaseSeeder.defaultParserRules(1_700_000_000_000L)

        val variant = engine.parse(
            packageName = com.kopilochka.app.data.local.DefaultIds.PKG_BYBIT,
            title = "[Bybit Card] Your USDT Auto Cashback is successfully redeemed!",
            text = "Your 500 Reward Points have successfully redeemed into ~1.00 USDT in USDT on 2026-12-22.",
            rules = combinedRules
        )
        assertTrue("Expected Ignored for similar cashback variant, got $variant", variant is ParseResult.Ignored)

        val unrelated = engine.parse(
            packageName = com.kopilochka.app.data.local.DefaultIds.PKG_BYBIT,
            title = "[Bybit Card] Payment successful",
            text = "You paid 15.50 USD",
            rules = combinedRules
        )
        assertTrue("Expected Matched for unrelated payment, got $unrelated", unrelated is ParseResult.Matched)
        unrelated as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, unrelated.type)
        assertEquals(0, BigDecimal("15.50").compareTo(unrelated.amount))
        assertEquals("USD", unrelated.currency)
    }
}
