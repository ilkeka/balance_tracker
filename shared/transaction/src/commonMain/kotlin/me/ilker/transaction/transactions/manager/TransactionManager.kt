package me.ilker.transaction.transactions.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getLocalDate
import me.ilker.core.Manager
import me.ilker.core.extensions.round
import me.ilker.transaction.transactions.TransactionIntent
import me.ilker.transaction.transactions.TransactionSideEffect
import me.ilker.transaction.transactions.TransactionState
import me.ilker.transaction.transactions.totalsForMonth

class TransactionManager(
    private val sdk: BalanceTrackerSDK,
    yearMonth: String
) : Manager<TransactionState, TransactionIntent, TransactionSideEffect>() {
    private val transactionMonth: YearMonth = YearMonth.parse(yearMonth)

    override fun sendIntent(intent: TransactionIntent) {
        when (intent) {
            is TransactionIntent.SetBudget -> saveBudget(amount = intent.amount)
            TransactionIntent.ClearBudget -> saveBudget(amount = 0.0)
        }
    }

    private fun saveBudget(amount: Double) {
        scope.launch {
            sdk.setBudget(
                yearMonth = transactionMonth,
                amount = amount.round(2)
            )
        }
    }

    override val state: StateFlow<TransactionState> = sdk
        .transactions
        .combine(sdk.budgets) { transactions, budgets ->
            val normalizedTransactions = transactions.map { transaction ->
                transaction.copy(amount = transaction.amount.round(2))
            }
            val transactionsForMonth = normalizedTransactions
                .filter { transaction -> transaction.getLocalDate().yearMonth == transactionMonth }
            val transactionsSorted = transactionsForMonth
                .sortedWith(
                    compareByDescending<TransactionDomainModel> { transaction ->
                        transaction.getLocalDate()
                    }.thenByDescending { transaction -> transaction.id }
                )
                .groupBy { transaction -> transaction.getLocalDate() }

            val currentTotals = normalizedTransactions.totalsForMonth(transactionMonth)
            val previousYearMonth = transactionMonth.minusMonth()
            val previousTotals = normalizedTransactions.totalsForMonth(previousYearMonth)

            val budget = budgets
                .firstOrNull { budget -> budget.yearMonth == transactionMonth }
                ?.amount
                ?.takeIf { amount -> amount > 0.0 }

            TransactionState.Loaded(
                yearMonth = transactionMonth,
                balance = TransactionState.Loaded.BalanceUiModel(
                    balance = currentTotals.balance,
                    expense = currentTotals.expense,
                    income = currentTotals.income
                ),
                previousMonth = TransactionState.Loaded.PreviousMonthUiModel(
                    yearMonth = previousYearMonth,
                    expense = previousTotals.expense,
                    income = previousTotals.income,
                    hasTransactions = previousTotals.hasTransactions
                ),
                categoryTotals = transactionsForMonth
                    .groupBy { transaction -> transaction.category to transaction.type }
                    .map { (categoryAndType, monthlyTransactions) ->
                        val (category, type) = categoryAndType

                        TransactionState.Loaded.CategoryTotalUiModel(
                            category = category,
                            type = type,
                            amount = monthlyTransactions.sumOf { transaction -> transaction.amount }.round(2)
                        )
                    }
                    .sortedWith(
                        compareBy(
                            { it.type != TransactionType.Expense },
                            { -it.amount }
                        )
                    ),
                transactions = transactionsSorted,
                budget = budget
            )
        }
        .stateIn(
        scope = scope,
        started = SharingStarted.Lazily,
        initialValue = TransactionState.InitialState
    )

    override val sideEffect: Channel<TransactionSideEffect> = Channel(capacity = 1)
}
