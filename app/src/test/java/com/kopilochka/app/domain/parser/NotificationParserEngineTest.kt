package com.kopilochka.app.domain.parser

import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.DefaultIds
import com.kopilochka.app.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId

class NotificationParserEngineTest {

    private val engine = NotificationParserEngine()
    private val rules = DatabaseSeeder.defaultParserRules(now = 1_700_000_000_000L)
    private val vnZone = ZoneId.of("Asia/Ho_Chi_Minh")

    @Test
    fun `parses VietinBank expense push from screenshot`() {
        val text = """
            VietinBank:20/12/2026 03:02
            TK:107888445016
            GD:-148,000 VND
            SDC:18,238 VND
            ND:MoMo CASHIN 0562137304 162915113790 2009
        """.trimIndent()

        val result = engine.parse(
            packageName = DefaultIds.PKG_VIETINBANK,
            title = "Уведомление пользовательского приложения",
            text = text,
            rules = rules,
            zoneId = vnZone
        )

        assertTrue(result is ParseResult.Matched)
        val matched = result as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, matched.type)
        assertEquals(0, BigDecimal("148000").compareTo(matched.amount))
        assertEquals("VND", matched.currency)
        assertEquals(0, BigDecimal("18238").compareTo(matched.balanceAfter!!))
        assertEquals("107888445016", matched.accountNumber)
        assertEquals("MoMo CASHIN 0562137304 162915113790 2009", matched.note)

        val expectedTs = LocalDateTime.of(2026, 12, 20, 3, 2).atZone(vnZone).toInstant().toEpochMilli()
        assertEquals(expectedTs, matched.parsedTimestamp)
    }

    @Test
    fun `parses VietinBank income push from screenshot`() {
        val text = """
            VietinBank:20/12/2026 02:56
            TK:107888445016
            GD:+140,000 VND
            SDC:166,238 VND
            ND:140D61220R6Q9K5H 121957409788
        """.trimIndent()

        val result = engine.parse(
            packageName = DefaultIds.PKG_VIETINBANK,
            title = "",
            text = text,
            rules = rules,
            zoneId = vnZone
        )

        assertTrue(result is ParseResult.Matched)
        val matched = result as ParseResult.Matched
        assertEquals(TransactionType.INCOME, matched.type)
        assertEquals(0, BigDecimal("140000").compareTo(matched.amount))
        assertEquals("VND", matched.currency)
        assertEquals(0, BigDecimal("166238").compareTo(matched.balanceAfter!!))
        assertEquals("107888445016", matched.accountNumber)
        assertEquals("140D61220R6Q9K5H 121957409788", matched.note)
    }

    @Test
    fun `parses all three Binance VietQR screenshot pushes`() {
        val samples = listOf(
            "You made a payment of 755000 VND via VietQR." to "755000",
            "You made a payment of 112811 VND via VietQR." to "112811",
            "You made a payment of 118000 VND via VietQR." to "118000"
        )
        for ((text, expectedAmount) in samples) {
            val result = engine.parse(
                packageName = DefaultIds.PKG_BINANCE,
                title = "You made a payment via VietQR",
                text = text,
                rules = rules
            )
            assertTrue("Expected Matched for: $text", result is ParseResult.Matched)
            val matched = result as ParseResult.Matched
            assertEquals(TransactionType.EXPENSE, matched.type)
            assertEquals(0, BigDecimal(expectedAmount).compareTo(matched.amount))
            assertEquals("VND", matched.currency)
            assertEquals("VietQR", matched.note)
        }
    }

    @Test
    fun `ignores Bybit P2P unread message noise from screenshot`() {
        val result = engine.parse(
            packageName = DefaultIds.PKG_BYBIT,
            title = "[P2P] unread message(s)",
            text = "у вас есть непрочитанные сообщения. Нажмите, чтобы посмотреть.",
            rules = rules
        )
        assertTrue(result is ParseResult.Ignored)
    }

    @Test
    fun `parses Binance, Bybit, and LBank deposit and withdrawal presets`() {
        val binanceDeposit = engine.parse(
            DefaultIds.PKG_BINANCE,
            "Deposit Successful",
            "Your deposit of 250.5 USDT has been credited to your Spot Wallet.",
            rules
        ) as ParseResult.Matched
        assertEquals(TransactionType.INCOME, binanceDeposit.type)
        assertEquals(0, BigDecimal("250.5").compareTo(binanceDeposit.amount))
        assertEquals("USDT", binanceDeposit.currency)

        val bybitWithdraw = engine.parse(
            DefaultIds.PKG_BYBIT,
            "Вывод средств выполнен",
            "Успешный вывод 100 USDT на адрес T...",
            rules
        ) as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, bybitWithdraw.type)
        assertEquals(0, BigDecimal("100").compareTo(bybitWithdraw.amount))
        assertEquals("USDT", bybitWithdraw.currency)

        val lbankDeposit = engine.parse(
            DefaultIds.PKG_LBANK,
            "Deposit confirmed",
            "Deposit of 0.005 BTC succeeded.",
            rules
        ) as ParseResult.Matched
        assertEquals(TransactionType.INCOME, lbankDeposit.type)
        assertEquals(0, BigDecimal("0.005").compareTo(lbankDeposit.amount))
        assertEquals("BTC", lbankDeposit.currency)
    }

    @Test
    fun `AmountParser handles comma and dot formats`() {
        assertEquals(0, BigDecimal("148000").compareTo(AmountParser.parse("148,000")!!))
        assertEquals(0, BigDecimal("1250.50").compareTo(AmountParser.parse("1,250.50")!!))
        assertEquals(0, BigDecimal("755000").compareTo(AmountParser.parse("755000")!!))
        assertEquals(0, BigDecimal("0.00042").compareTo(AmountParser.parse("0.00042")!!))
        assertEquals(0, BigDecimal("100.5").compareTo(AmountParser.parse("100,50")!!))
        assertEquals(0, BigDecimal("1250.5").compareTo(AmountParser.parse("1.250,50")!!))
        assertNull(AmountParser.parse("abc"))
        assertNull(AmountParser.parse(""))
    }

    @Test
    fun `rejects stopword pseudo-currencies`() {
        val result = engine.parse(
            DefaultIds.PKG_BINANCE,
            "Payment",
            "You made a payment of 100 VIA something",
            rules
        )
        assertTrue(result is ParseResult.Unparsed)
    }

    @Test
    fun `parses Bybit Card USDT Auto Cashback screenshot as INCOME in USDT not Reward Points`() {
        val result = engine.parse(
            packageName = DefaultIds.PKG_BYBIT,
            title = "[Bybit Card] Your USDT Auto Cashback is successfully redeemed!",
            text = "Your 213 Reward Points have successfully redeemed into ~0.4260 USDT in USDT on 2026-12-21. Click to check the details",
            rules = rules
        )
        assertTrue("Expected Matched, got $result", result is ParseResult.Matched)
        val matched = result as ParseResult.Matched
        assertEquals("prule_bybit_cashback", matched.ruleId)
        assertEquals(TransactionType.INCOME, matched.type)
        assertEquals(0, BigDecimal("0.4260").compareTo(matched.amount))
        assertEquals("USDT", matched.currency)
    }

    @Test
    fun `Bybit Card regular payment still parses as EXPENSE`() {
        val result = engine.parse(
            packageName = DefaultIds.PKG_BYBIT,
            title = "[Bybit Card] Payment successful",
            text = "You paid 15.50 USD at Grab VN",
            rules = rules
        )
        assertTrue("Expected Matched, got $result", result is ParseResult.Matched)
        val matched = result as ParseResult.Matched
        assertEquals(TransactionType.EXPENSE, matched.type)
        assertEquals(0, BigDecimal("15.50").compareTo(matched.amount))
        assertEquals("USD", matched.currency)
    }

    @Test
    fun `rejects Reward and Points as pseudo-currencies`() {
        val rewardResult = engine.parse(
            DefaultIds.PKG_BYBIT,
            "Bonus",
            "You received 213 Reward today",
            rules,
            useHeuristicFallback = false
        )
        assertTrue("Expected Unparsed for Reward, got $rewardResult", rewardResult is ParseResult.Unparsed)

        val pointsResult = engine.parse(
            DefaultIds.PKG_BYBIT,
            "Bonus",
            "You received 213 Points today",
            rules,
            useHeuristicFallback = false
        )
        assertTrue("Expected Unparsed for Points, got $pointsResult", pointsResult is ParseResult.Unparsed)
    }

    @Test
    fun `ignores declined payments, promos, and payment reminders even when Level 1 MATCH rules match`() {
        val declined = engine.parse(
            DefaultIds.PKG_BINANCE,
            "Payment failed",
            "Your payment of 100 USDT was declined due to insufficient balance.",
            rules
        )
        assertTrue("Expected Ignored for declined payment, got $declined", declined is ParseResult.Ignored)

        val reminder = engine.parse(
            DefaultIds.PKG_BINANCE,
            "Payment reminder",
            "Upcoming payment of 500,000 VND is due tomorrow.",
            rules
        )
        assertTrue("Expected Ignored for reminder, got $reminder", reminder is ParseResult.Ignored)

        val promo = engine.parse(
            DefaultIds.PKG_LBANK,
            "Special offer",
            "Earn up to 50 USDT bonus on your next deposit!",
            rules
        )
        assertTrue("Expected Ignored for promo, got $promo", promo is ParseResult.Ignored)
    }
}
