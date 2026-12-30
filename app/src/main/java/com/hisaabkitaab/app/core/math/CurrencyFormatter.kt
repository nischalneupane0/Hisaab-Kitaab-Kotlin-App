package com.hisaabkitaab.app.core.math

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.pow

data class CurrencyMeta(
    val code: String,
    val symbol: String,
    val name: String,
    val decimals: Int = 2,
)

object CurrencyFormatter {
    val supportedCurrencies: List<CurrencyMeta> = listOf(
        CurrencyMeta("NPR", "Rs ", "Nepalese Rupee", 2),
        CurrencyMeta("INR", "₹", "Indian Rupee", 2),
        CurrencyMeta("USD", "$", "US Dollar", 2),
        CurrencyMeta("EUR", "€", "Euro", 2),
        CurrencyMeta("GBP", "£", "British Pound", 2),
        CurrencyMeta("AUD", "A$", "Australian Dollar", 2),
        CurrencyMeta("CAD", "C$", "Canadian Dollar", 2),
        CurrencyMeta("JPY", "¥", "Japanese Yen", 0),
    )

    private val byCode = supportedCurrencies.associateBy { it.code }

    fun getMeta(code: String): CurrencyMeta =
        byCode[code.uppercase()] ?: CurrencyMeta(code.uppercase(), "${code.uppercase()} ", code.uppercase(), 2)

    fun toMinorUnits(input: String, currencyCode: String): Long {
        val cleaned = input.trim().replace(",", "")
        require(cleaned.isNotEmpty()) { "Amount is required" }
        val meta = getMeta(currencyCode)
        val factor = BigDecimal.TEN.pow(meta.decimals)
        val bd = BigDecimal(cleaned).multiply(factor).setScale(0, RoundingMode.HALF_UP)
        return bd.longValueExact()
    }

    fun fromMinorUnits(minor: Long, currencyCode: String): String {
        val meta = getMeta(currencyCode)
        if (meta.decimals == 0) return minor.toString()
        val factor = BigDecimal.TEN.pow(meta.decimals)
        val bd = BigDecimal(minor).divide(factor, meta.decimals, RoundingMode.HALF_UP)
        return bd.stripTrailingZeros().toPlainString()
    }

    data class FormattedParts(
        val sign: String,
        val symbol: String,
        val whole: String,
        val fraction: String,
    )

    fun formatParts(minor: Long, currencyCode: String, showSign: Boolean = false): FormattedParts {
        val meta = getMeta(currencyCode)
        val factor = 10.0.pow(meta.decimals.toDouble())
        val major = abs(minor).toDouble() / factor
        val pattern = if (meta.decimals == 0) "#,##0" else "#,##0.${"0".repeat(meta.decimals)}"
        val formatted = DecimalFormat(pattern).format(major)
        val dotIdx = formatted.indexOf('.')
        val whole = if (dotIdx >= 0) formatted.substring(0, dotIdx) else formatted
        val fraction = if (dotIdx >= 0) formatted.substring(dotIdx) else ""
        val sign = when {
            minor < 0 -> "-"
            showSign && minor > 0 -> "+"
            else -> ""
        }
        return FormattedParts(sign, meta.symbol.trim(), whole, fraction)
    }

    fun format(minor: Long, currencyCode: String, showSign: Boolean = false): String {
        val meta = getMeta(currencyCode)
        val factor = 10.0.pow(meta.decimals.toDouble())
        val major = abs(minor).toDouble() / factor
        val pattern = if (meta.decimals == 0) "#,##0" else "#,##0.${"0".repeat(meta.decimals)}"
        val formatted = DecimalFormat(pattern).format(major)
        val sign = when {
            minor < 0 -> "-"
            showSign && minor > 0 -> "+"
            else -> ""
        }
        return "$sign${meta.symbol}$formatted"
    }
}
