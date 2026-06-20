package com.davoyans.expenser.util

import com.davoyans.expenser.domain.model.CurrencyCode
import java.text.NumberFormat
import java.util.Locale

object MoneyFormatter {
    private val commaFormat = NumberFormat.getNumberInstance(Locale.US).apply { isGroupingUsed = true }

    fun format(amountMinor: Long, currency: CurrencyCode): String = when (currency) {
        CurrencyCode.AMD -> "${commaFormat.format(amountMinor)} ֏"
        CurrencyCode.USD -> "$${String.format(Locale.US, "%.2f", amountMinor / 100.0)}"
        CurrencyCode.EUR -> "${String.format(Locale.US, "%.2f", amountMinor / 100.0)} €"
        CurrencyCode.GEL -> "${String.format(Locale.US, "%.2f", amountMinor / 100.0)} ₾"
        CurrencyCode.RUB -> "${String.format(Locale.US, "%.2f", amountMinor / 100.0)} ₽"
    }

    fun format(amountMinor: Long, currencyCode: String): String =
        format(amountMinor, CurrencyCode.fromCode(currencyCode))

    /** Format using a raw currency code string — handles codes not in the CurrencyCode enum. */
    fun formatRaw(amountMinor: Long, currencyCode: String): String {
        val known = CurrencyCode.entries.firstOrNull { it.code == currencyCode.uppercase() }
        return if (known != null) format(amountMinor, known)
        else "${String.format(Locale.US, "%.2f", amountMinor / 100.0)} $currencyCode"
    }

    /** Format a minor-unit amount using explicit minorFactor and decimalDigits (for CurrencyEntity). */
    fun formatWithFactor(amountMinor: Long, currencyCode: String, minorFactor: Int, decimalDigits: Int): String {
        return if (minorFactor <= 1) {
            "${commaFormat.format(amountMinor)} $currencyCode"
        } else {
            "${String.format(Locale.US, "%.${decimalDigits}f", amountMinor.toDouble() / minorFactor)} $currencyCode"
        }
    }

    /** Parse display string to amountMinor. Returns null if invalid. */
    fun parseInput(input: String, currency: CurrencyCode): Long? {
        val cleaned = input.trim().replace(",", "")
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value < 0) return null
        return when (currency) {
            CurrencyCode.AMD -> value.toLong()
            CurrencyCode.USD, CurrencyCode.EUR, CurrencyCode.GEL, CurrencyCode.RUB -> (value * 100).toLong()
        }
    }

    /** Returns a display-friendly amount string for input field (e.g. "12500" for AMD, "12.34" for USD). */
    fun toDisplayInput(amountMinor: Long, currency: CurrencyCode): String = when (currency) {
        CurrencyCode.AMD -> amountMinor.toString()
        CurrencyCode.USD, CurrencyCode.EUR, CurrencyCode.GEL, CurrencyCode.RUB -> String.format(Locale.US, "%.2f", amountMinor / 100.0)
    }
}
