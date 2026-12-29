package com.autoledger.app

import com.autoledger.app.domain.parser.MoneyParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyParserTest {
    @Test
    fun parseAmountsWithSymbolsAndCommas() {
        assertEquals(3250L, MoneyParser.parseMinorUnits("¥32.50"))
        assertEquals(123456L, MoneyParser.parseMinorUnits("1,234.56"))
        assertEquals(10000L, MoneyParser.parseMinorUnits("100"))
        assertEquals(1999L, MoneyParser.parseMinorUnits("USD 19.99"))
        assertEquals(500L, MoneyParser.parseMinorUnits("5.0"))
        assertNull(MoneyParser.parseMinorUnits("0.00"))
        assertNull(MoneyParser.parseMinorUnits("abc"))
    }

    @Test
    fun normalizeCommonCurrencies() {
        assertEquals("CNY", MoneyParser.normalizeCurrency("人民币"))
        assertEquals("CNY", MoneyParser.normalizeCurrency("RMB"))
        assertEquals("CNY", MoneyParser.normalizeCurrency("元"))
        assertEquals("USD", MoneyParser.normalizeCurrency("美元"))
        assertEquals("USD", MoneyParser.normalizeCurrency("USD"))
        assertEquals("JPY", MoneyParser.normalizeCurrency("日元"))
        assertEquals("EUR", MoneyParser.normalizeCurrency("欧元"))
        assertEquals("HKD", MoneyParser.normalizeCurrency("港币"))
        assertEquals("GBP", MoneyParser.normalizeCurrency("英镑"))
        assertEquals("CNY", MoneyParser.normalizeCurrency(null, "CNY"))
    }

    @Test
    fun formatMinorUnitsProperly() {
        assertEquals("¥35.50", MoneyParser.formatMinorUnits(3550L, "CNY"))
        assertEquals("USD 19.99", MoneyParser.formatMinorUnits(1999L, "USD"))
        assertEquals("EUR 12.50", MoneyParser.formatMinorUnits(1250L, "EUR"))
        assertEquals("35.50", MoneyParser.formatPlainDecimal(3550L))
    }
}
