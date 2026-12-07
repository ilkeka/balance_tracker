package me.ilker.transaction.transactions

import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getLocalDate
import me.ilker.core.extensions.round

/**
 * Expense and income totals for a single month.
 *
 * Used by the month screen both for the selected month and for the previous one, so the
 * month-over-month comparison is computed from the same definition.
 */
internal data class MonthTotals(
    val expense: Double,
    val income: Double,
    val transactionCount: Int
) {
    val balance: Double get() = (income - expense).round(2)

    val hasTransactions: Boolean get() = transactionCount > 0
}

internal fun List<TransactionDomainModel>.totalsForMonth(yearMonth: YearMonth): MonthTotals {
    val transactionsForMonth = filter { transaction ->
        transaction.getLocalDate().yearMonth == yearMonth
    }
    val expense = transactionsForMonth
        .filter { transaction -> transaction.type == TransactionType.Expense }
        .sumOf { transaction -> transaction.amount }
        .round(2)
    val income = transactionsForMonth
        .filter { transaction -> transaction.type == TransactionType.Income }
        .sumOf { transaction -> transaction.amount }
        .round(2)

    return MonthTotals(
        expense = expense,
        income = income,
        transactionCount = transactionsForMonth.size
    )
}
