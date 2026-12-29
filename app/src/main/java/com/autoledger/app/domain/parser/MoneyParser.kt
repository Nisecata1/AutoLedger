package com.autoledger.app.domain.parser

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

object MoneyParser {
    private val CLEAN_PATTERN = Regex("[,\\s¥￥\$€£]")
    private val NUMBER_PATTERN = Regex("[0-9]+(?:\\.[0-9]{1,2})?")

    fun parseMinorUnits(raw: String): Long? {
        val cleaned = raw.trim().replace(CLEAN_PATTERN, "")
        val token = NUMBER_PATTERN.find(cleaned)?.value ?: return null
        return try {
            val scaled = BigDecimal(token)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
            if (scaled > 0L) scaled else null
        } catch (_: Exception) {
            null
        }
    }

    fun formatMinorUnits(amountMinor: Long, currency: String = "CNY"): String {
        val absValue = BigDecimal(amountMinor).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        val formattedNumber = String.format(Locale.US, "%.2f", absValue)
        val code = currency.uppercase(Locale.ROOT)
        return when (code) {
            "CNY" -> "¥$formattedNumber"
            "USD" -> "USD $formattedNumber"
            "EUR" -> "EUR $formattedNumber"
            "JPY" -> "JPY $formattedNumber"
            "HKD" -> "HKD $formattedNumber"
            "GBP" -> "GBP $formattedNumber"
            else -> "$code $formattedNumber"
        }
    }

    fun formatPlainDecimal(amountMinor: Long): String {
        val value = BigDecimal(amountMinor).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        return String.format(Locale.US, "%.2f", value)
    }

    fun normalizeCurrency(raw: String?, fallback: String = "CNY"): String {
        val token = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (token.isEmpty()) return fallback.uppercase(Locale.ROOT)
        return when {
            token in setOf("CNY", "RMB", "人民币", "元", "¥", "￥") -> "CNY"
            token in setOf("USD", "美元", "美金", "$") -> "USD"
            token in setOf("JPY", "日元") -> "JPY"
            token in setOf("EUR", "欧元", "€") -> "EUR"
            token in setOf("HKD", "港币", "港元") -> "HKD"
            token in setOf("GBP", "英镑", "£") -> "GBP"
            token in setOf("AUD", "澳元") -> "AUD"
            token in setOf("CAD", "加元") -> "CAD"
            token in setOf("SGD", "新元", "新加坡元") -> "SGD"
            token in setOf("KRW", "韩元") -> "KRW"
            else -> token
        }
    }
}
