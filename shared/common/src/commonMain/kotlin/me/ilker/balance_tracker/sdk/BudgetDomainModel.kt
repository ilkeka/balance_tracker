package me.ilker.balance_tracker.sdk

import kotlinx.datetime.YearMonth

/**
 * The overall spending limit for one calendar month.
 *
 * An [amount] of zero means the month has no limit; the row is kept so that clearing a limit is a
 * change that can reach the other device.
 */
data class BudgetDomainModel(
    val yearMonth: YearMonth,
    val amount: Double
)
