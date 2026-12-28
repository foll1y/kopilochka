package com.kopilochka.app.domain.merchant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MerchantCleanerTest {

    @Test
    fun `cleans VietinBank MoMo push and extracts counterparty phone account`() {
        val result = MerchantCleaner.analyze(
            rawNote = "MoMo CASHIN 0562137304 162915113790 2009",
            rawTitle = "Уведомление пользовательского приложения",
            rawText = "VietinBank:20/12/2026 03:02\nTK:107888445016\nGD:-148,000 VND\nSDC:18,238 VND\nND:MoMo CASHIN 0562137304 162915113790 2009",
            ownAccountNumber = "107888445016",
            fallbackAccountName = "VietinBank"
        )
        assertEquals("MoMo", result.merchant)
        assertEquals("0562137304", result.counterpartyAccount)
        assertEquals("MoMo", result.cleanKeyword)
        assertFalse(result.allAccountCandidates.contains("107888445016"))
    }

    @Test
    fun `falls back to bank name when ND only contains transaction code and account`() {
        val result = MerchantCleaner.analyze(
            rawNote = "140D61220R6Q9K5H 121957409788",
            rawTitle = "",
            rawText = "VietinBank:20/12/2026 02:56\nTK:107888445016\nGD:+140,000 VND\nSDC:166,238 VND\nND:140D61220R6Q9K5H 121957409788",
            ownAccountNumber = "107888445016",
            fallbackAccountName = "VietinBank"
        )
        assertEquals("VietinBank", result.merchant)
        assertEquals("121957409788", result.counterpartyAccount)
        assertNull(result.cleanKeyword)
    }

    @Test
    fun `strips CT DEN prefix and normalizes Vietnamese recipient name`() {
        val result = MerchantCleaner.analyze(
            rawNote = "CT DEN:0987654321 NGUYEN VAN A chuyen tien",
            rawTitle = null,
            rawText = null,
            ownAccountNumber = "107888445016",
            fallbackAccountName = "VietinBank"
        )
        assertEquals("Nguyen Van A", result.merchant)
        assertEquals("0987654321", result.counterpartyAccount)
    }

    @Test
    fun `ignores MBVCB dotted bank reference when extracting counterparty account`() {
        val result = MerchantCleaner.analyze(
            rawNote = "MBVCB.5512345678.012345.HIGHLANDS COFFEE Q1",
            rawTitle = null,
            rawText = null,
            ownAccountNumber = "107888445016",
            fallbackAccountName = "VietinBank"
        )
        assertEquals("Highlands Coffee Q1", result.merchant)
        assertNull(result.counterpartyAccount)
    }

    @Test
    fun `does not treat own account number as counterparty account`() {
        val result = MerchantCleaner.analyze(
            rawNote = null,
            rawTitle = "iPay",
            rawText = "TK:107888445016\nGD:-50,000 VND\nSDC:100,000 VND",
            ownAccountNumber = "107888445016",
            fallbackAccountName = "VietinBank"
        )
        assertNull(result.counterpartyAccount)
    }

    @Test
    fun `keeps VietQR brand intact for Binance VietQR payments`() {
        val result = MerchantCleaner.analyze(
            rawNote = "VietQR",
            rawTitle = "You made a payment via VietQR",
            rawText = "You made a payment of 755000 VND via VietQR.",
            ownAccountNumber = null,
            fallbackAccountName = "Binance"
        )
        assertEquals("VietQR", result.merchant)
        assertEquals("VietQR", result.cleanKeyword)
    }

    @Test
    fun `suggestMatchKeyword ignores generic payment methods like VietQR`() {
        assertNull(MerchantCleaner.suggestMatchKeyword("VietQR", "VietQR", "Binance"))
        assertNull(MerchantCleaner.suggestMatchKeyword("Bybit Pay", "Payment", "Bybit"))
        assertEquals("Highlands Coffee", MerchantCleaner.suggestMatchKeyword("Highlands Coffee", "ND:HIGHLANDS COFFEE", "VietinBank"))
    }
}
