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
}
