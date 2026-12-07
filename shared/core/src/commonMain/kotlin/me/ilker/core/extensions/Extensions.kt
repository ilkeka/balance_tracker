package me.ilker.core.extensions

import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToLong

fun Double.round(decimals: Int): Double {
    var multiplier = 1.toDouble()
    repeat(decimals) { multiplier *= 10 }
    return round(this * multiplier) / multiplier
}

fun Double.hasDecimals() = this % 1.toDouble() != 0.toDouble()

/**
 * Formats an amount with at most two decimal digits, dropping trailing zeros.
 *
 * Rounding happens on the integer number of cents so floating-point noise such as
 * `0.30000000000000004` never reaches the UI.
 */
fun Double.toHumanReadableValue(): String {
    val cents = (this * 100.0).roundToLong()
    val sign = if (cents < 0) "-" else ""
    val absoluteCents = abs(cents)
    val whole = absoluteCents / 100
    val fraction = (absoluteCents % 100).toInt()

    return when {
        fraction == 0 -> "$sign$whole"
        fraction % 10 == 0 -> "$sign$whole.${fraction / 10}"
        else -> "$sign$whole.${fraction.toString().padStart(2, '0')}"
    }
}
