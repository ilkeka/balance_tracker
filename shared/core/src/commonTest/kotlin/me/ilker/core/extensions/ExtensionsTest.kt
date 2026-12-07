package me.ilker.core.extensions

import kotlin.test.Test
import kotlin.test.assertEquals

class ExtensionsTest {

    @Test
    fun keepsAtMostTwoDecimalDigits() {
        assertEquals("12.34", 12.341.toHumanReadableValue())
        assertEquals("12.35", 12.346.toHumanReadableValue())
        assertEquals("12.35", 12.3456.toHumanReadableValue())
    }

    @Test
    fun dropsTrailingZeros() {
        assertEquals("10", 10.0.toHumanReadableValue())
        assertEquals("10.5", 10.5.toHumanReadableValue())
        assertEquals("10.5", 10.50.toHumanReadableValue())
        assertEquals("10.05", 10.05.toHumanReadableValue())
    }

    @Test
    fun hidesFloatingPointNoise() {
        assertEquals("0.3", (0.1 + 0.2).toHumanReadableValue())
        assertEquals("69.8", (100.13 - 30.33).toHumanReadableValue())
    }

    @Test
    fun formatsNegativeAmounts() {
        assertEquals("-1.5", (-1.5).toHumanReadableValue())
        assertEquals("-0.05", (-0.05).toHumanReadableValue())
        assertEquals("0", (-0.004).toHumanReadableValue())
    }

    @Test
    fun roundsUpToTheNextWholeNumber() {
        assertEquals("1", 0.999.toHumanReadableValue())
    }
}
