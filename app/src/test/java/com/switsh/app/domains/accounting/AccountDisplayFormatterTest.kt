package com.switsh.app.domains.accounting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountDisplayFormatterTest {
    /** JDK and Android use different no-break spaces for grouping; compare with plain spaces. */
    private fun plain(value: String?) = value?.replace(' ', ' ')?.replace(' ', ' ')

    @Test
    fun formatsUsdWithTwoDecimalsAndCurrencySymbol() {
        assertEquals("$ 1 565,40", plain(AccountDisplayFormatter.money("1565.4", AccountingCurrency.USD, "fr")))
        assertEquals("$ 1,565.40", plain(AccountDisplayFormatter.money("1565.4", AccountingCurrency.USD, "en")))
    }

    @Test
    fun formatsCdfWithoutTrailingZeroDecimals() {
        assertEquals("628 400 CDF", plain(AccountDisplayFormatter.money("628400.00", AccountingCurrency.CDF, "ln")))
        assertEquals("628 400,5 CDF", plain(AccountDisplayFormatter.money("628400.50", AccountingCurrency.CDF, "fr")))
    }

    @Test
    fun missingOrInvalidAmountsAreNull() {
        assertNull(AccountDisplayFormatter.money(null, AccountingCurrency.USD, "fr"))
        assertNull(AccountDisplayFormatter.money("abc", AccountingCurrency.USD, "fr"))
        assertNull(AccountDisplayFormatter.rate(null, "fr"))
    }

    @Test
    fun formatsRateAndDate() {
        assertEquals("2 850,5", plain(AccountDisplayFormatter.rate("2850.5", "fr")))
        assertEquals("6 Nov 2026", AccountDisplayFormatter.date("2026-11-06", "en"))
        assertEquals("not-a-date", AccountDisplayFormatter.date("not-a-date", "fr"))
    }

    @Test
    fun computesProgressTowardTarget() {
        assertEquals(57, AccountDisplayFormatter.progressPercent("340.00", "600.00"))
        assertEquals(100, AccountDisplayFormatter.progressPercent("900", "600"))
        assertNull(AccountDisplayFormatter.progressPercent("340", null))
        assertNull(AccountDisplayFormatter.progressPercent("340", "0"))
    }

    @Test
    fun sumsReadableAmounts() {
        assertEquals("460.00", AccountDisplayFormatter.sum(listOf("340.00", "120.00", null, "x")))
    }
}
