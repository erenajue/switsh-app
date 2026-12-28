package com.switsh.app.domains.accounting

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/** Turns the accounting API's decimal strings into the amounts shown on the accounts screen. */
object AccountDisplayFormatter {
    private const val NBSP = ' '

    /** "$ 820,00" for USD, "628 400 CDF" for CDF; null when the amount is missing or not a number. */
    fun money(amount: String?, currency: AccountingCurrency?, languageCode: String): String? {
        val value = amount?.trim()?.toBigDecimalOrNull() ?: return null
        return when (currency) {
            AccountingCurrency.USD -> "$$NBSP${number(value, 2, 2, languageCode)}"
            AccountingCurrency.CDF -> "${number(value, 0, 2, languageCode)}${NBSP}CDF"
            null -> number(value, 0, 2, languageCode)
        }
    }

    /** The USD/CDF rate with grouping, e.g. "2 850,5". */
    fun rate(rate: String?, languageCode: String): String? {
        val value = rate?.trim()?.toBigDecimalOrNull() ?: return null
        return number(value, 0, 4, languageCode)
    }

    /** An ISO date ("2026-11-06") shown as "6 nov. 2026"; the raw value when it cannot be parsed. */
    fun date(isoDate: String?, languageCode: String): String? {
        val raw = isoDate?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
        val position = ParsePosition(0)
        val parsed = parser.parse(raw, position)
        if (parsed == null || position.index != raw.length) return raw
        return SimpleDateFormat("d MMM yyyy", locale(languageCode)).format(parsed)
    }

    /** Share of the target already saved, 0–100; null without a positive target or a readable balance. */
    fun progressPercent(balance: String?, target: String?): Int? {
        val saved = balance?.trim()?.toBigDecimalOrNull() ?: return null
        val goal = target?.trim()?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return null
        return saved.multiply(BigDecimal(100)).divide(goal, 0, RoundingMode.HALF_UP).toInt().coerceIn(0, 100)
    }

    /** Sum of the readable amounts, as a plain decimal string. */
    fun sum(amounts: List<String?>): String =
        amounts.mapNotNull { it?.trim()?.toBigDecimalOrNull() }
            .fold(BigDecimal.ZERO, BigDecimal::add)
            .toPlainString()

    private fun number(value: BigDecimal, minFraction: Int, maxFraction: Int, languageCode: String): String =
        NumberFormat.getNumberInstance(locale(languageCode)).apply {
            minimumFractionDigits = minFraction
            maximumFractionDigits = maxFraction
            roundingMode = RoundingMode.HALF_EVEN
        }.format(value)

    /** English uses US conventions; every other app language follows the French conventions used in the DRC. */
    private fun locale(languageCode: String): Locale =
        if (languageCode.lowercase(Locale.ROOT) == "en") Locale.US else Locale.FRANCE
}
