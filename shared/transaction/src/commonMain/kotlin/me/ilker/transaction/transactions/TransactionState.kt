package me.ilker.transaction.transactions

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.core.State

sealed class TransactionState : State {
    data object InitialState: TransactionState()

    data class Loaded(
        val yearMonth: YearMonth,
        val balance: BalanceUiModel?,
        val previousMonth: PreviousMonthUiModel,
        val categoryTotals: List<CategoryTotalUiModel>,
        val transactions: Map<LocalDate, List<TransactionDomainModel>>,
        /** Overall spending limit for this month, or null when the user has not set one. */
        val budget: Double? = null
    ) : TransactionState() {
        data class BalanceUiModel(
            val balance: Double,
            val expense: Double,
            val income: Double,
        )

        data class PreviousMonthUiModel(
            val yearMonth: YearMonth,
            val expense: Double,
            val income: Double,
            val hasTransactions: Boolean,
        )

        data class CategoryTotalUiModel(
            val category: TransactionCategory,
            val type: TransactionType,
            val amount: Double
        )
    }
}

sealed class ModalBottomSheetState {
    data class ShowOptions(
        val transactionId: Long
    ) : ModalBottomSheetState()
}
