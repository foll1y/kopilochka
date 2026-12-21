package com.kopilochka.app.domain.parser

import com.kopilochka.app.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class SmartFinancialHeuristicParserTest {

    @Test
    fun `parses amount placed before deposit or withdrawal keyword`() {
        val en = SmartFinancialHeuristicParser.analyze(
            "Deposit Confirmed",
            "100 USDT has been deposited to your Funding Wallet."
        )
        assertTrue("Expected Matched, got $en", en is ParseResult.Matched)
        en as ParseResult.Matched
        assertEquals(TransactionType.INCOME, en.type)
        assertEquals(0, BigDecimal("100").compareTo(en.amount))
        assertEquals("USDT", en.currency)

        val ru = SmartFinancialHeuristicParser.analyze(
            "Bybit",
            "Ваши 250.5 USDT успешно выведены на внешний адрес."
        )
        assertTrue("Expected Matched, got $ru", ru is ParseResult.Matched)
        ru as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, ru.type)
        assertEquals(0, BigDecimal("250.5").compareTo(ru.amount))
        assertEquals("USDT", ru.currency)
    }

    @Test
    fun `handles Vietnamese dot thousands and Russian space thousands`() {
        val vn = SmartFinancialHeuristicParser.analyze(
            "Giao dịch",
            "Thanh toán 148.000 VND thành công tại cửa hàng."
        )
        assertTrue("Expected Matched, got $vn", vn is ParseResult.Matched)
        vn as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, vn.type)
        assertEquals(0, BigDecimal("148000").compareTo(vn.amount))
        assertEquals("VND", vn.currency)

        val ru = SmartFinancialHeuristicParser.analyze(
            "Операция",
            "Списание 12 500 ₽ успешно выполнено."
        )
        assertTrue("Expected Matched, got $ru", ru is ParseResult.Matched)
        ru as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, ru.type)
        assertEquals(0, BigDecimal("12500").compareTo(ru.amount))
        assertEquals("RUB", ru.currency)
    }

    @Test
    fun `parses prefix currency symbols`() {
        val usd = SmartFinancialHeuristicParser.analyze(
            "Bybit Card",
            "\$15.50 paid at Grab VN."
        )
        assertTrue("Expected Matched, got $usd", usd is ParseResult.Matched)
        usd as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, usd.type)
        assertEquals(0, BigDecimal("15.50").compareTo(usd.amount))
        assertEquals("USD", usd.currency)

        val vnd = SmartFinancialHeuristicParser.analyze(
            "VietQR",
            "You spent ₫ 118,000 at Circle K."
        )
        assertTrue("Expected Matched, got $vnd", vnd is ParseResult.Matched)
        vnd as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, vnd.type)
        assertEquals(0, BigDecimal("118000").compareTo(vnd.amount))
        assertEquals("VND", vnd.currency)
    }

    @Test
    fun `separates transaction amount from fee and balance`() {
        val res = SmartFinancialHeuristicParser.analyze(
            "Payment",
            "Paid 50 USDT. Fee: 1 USDT. Balance: 450 USDT"
        )
        assertTrue("Expected Matched, got $res", res is ParseResult.Matched)
        res as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, res.type)
        assertEquals(0, BigDecimal("50").compareTo(res.amount))
        assertEquals("USDT", res.currency)
        assertEquals(0, BigDecimal("450").compareTo(res.balanceAfter!!))
    }

    @Test
    fun `rejects promo, failed, pending, and OTP notifications`() {
        assertTrue(
            SmartFinancialHeuristicParser.analyze(
                "Promo",
                "Deposit and get up to 500 USDT bonus!"
            ) is ParseResult.Ignored
        )
        assertTrue(
            SmartFinancialHeuristicParser.analyze(
                "Withdrawal",
                "Withdrawal failed: 100 USDT"
            ) is ParseResult.Ignored
        )
        assertTrue(
            SmartFinancialHeuristicParser.analyze(
                "Withdrawal",
                "Withdrawal request submitted: 100 USDT"
            ) is ParseResult.Ignored
        )
        assertTrue(
            SmartFinancialHeuristicParser.analyze(
                "Security",
                "Your verification code is 482910"
            ) is ParseResult.Ignored
        )
    }

    @Test
    fun `returns Suggested when direction is ambiguous`() {
        val res = SmartFinancialHeuristicParser.analyze(
            "Bybit Pay order update",
            "Order total 64,500 dong completed."
        )
        assertTrue("Expected Suggested, got $res", res is ParseResult.Suggested)
        res as ParseResult.Suggested
        assertEquals(0, BigDecimal("64500").compareTo(res.amount))
        assertEquals("VND", res.currency)
    }

    @Test
    fun `parses completed cashback redemption as INCOME and still ignores cashback promos`() {
        val completed = SmartFinancialHeuristicParser.analyze(
            "[Bybit Card] Your USDT Auto Cashback is successfully redeemed!",
            "Your 213 Reward Points have successfully redeemed into ~0.4260 USDT in USDT on 2026-12-21."
        )
        assertTrue("Expected Matched, got $completed", completed is ParseResult.Matched)
        completed as ParseResult.Matched
        assertEquals(TransactionType.INCOME, completed.type)
        assertEquals(0, BigDecimal("0.4260").compareTo(completed.amount))
        assertEquals("USDT", completed.currency)

        val promo = SmartFinancialHeuristicParser.analyze(
            "Bybit Card Promo",
            "Earn up to 10% cashback and 500 USDT bonus!"
        )
        assertTrue("Expected Ignored for promo, got $promo", promo is ParseResult.Ignored)
    }
}
