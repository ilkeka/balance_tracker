package me.ilker.transaction.transactions

import kotlinx.datetime.YearMonth
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MonthTotalsTest {

    @Test
    fun splitsExpensesAndIncomeAndIgnoresOtherMonths() {
        val transactions = listOf(
            transaction(amount = 10.111, on = "01/02/2026", type = TransactionType.Expense),
            transaction(amount = 20.222, on = "15/02/2026", type = TransactionType.Expense),
            transaction(amount = 100.126, on = "28/02/2026", type = TransactionType.Income),
            transaction(amount = 99.0, on = "01/03/2026", type = TransactionType.Expense),
            transaction(amount = 99.0, on = "31/01/2026", type = TransactionType.Income)
        )

        val totals = transactions.totalsForMonth(YearMonth(2026, 2))

        assertEquals(30.33, totals.expense)
        assertEquals(100.13, totals.income)
        assertEquals(69.8, totals.balance)
        assertEquals(3, totals.transactionCount)
        assertTrue(totals.hasTransactions)
    }

    @Test
    fun monthWithoutTransactionsHasZeroTotals() {
        val transactions = listOf(
            transaction(amount = 42.0, on = "01/02/2026", type = TransactionType.Expense)
        )

        val totals = transactions.totalsForMonth(YearMonth(2026, 1))

        assertEquals(0.0, totals.expense)
        assertEquals(0.0, totals.income)
        assertEquals(0.0, totals.balance)
        assertEquals(0, totals.transactionCount)
        assertFalse(totals.hasTransactions)
    }

    @Test
    fun emptyListHasNoTransactions() {
        val totals = emptyList<TransactionDomainModel>().totalsForMonth(YearMonth(2026, 2))

        assertEquals(0.0, totals.balance)
        assertFalse(totals.hasTransactions)
    }

    @Test
    fun balanceIsIncomeMinusExpense() {
        val transactions = listOf(
            transaction(amount = 120.0, on = "03/02/2026", type = TransactionType.Income),
            transaction(amount = 45.5, on = "04/02/2026", type = TransactionType.Expense)
        )

        val totals = transactions.totalsForMonth(YearMonth(2026, 2))

        assertEquals(74.5, totals.balance)
    }

    private fun transaction(
        amount: Double,
        on: String,
        type: TransactionType,
        id: Long = 1L
    ) = TransactionDomainModel(
        id = id,
        amount = amount,
        dateTime = on,
        type = type,
        category = TransactionCategory.Predefined.Other,
        description = null,
        originId = "test"
    )
}
