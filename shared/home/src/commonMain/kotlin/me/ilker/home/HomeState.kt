package me.ilker.home

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.core.State
import kotlin.time.Clock

sealed class HomeState(
    open val selectedDate: LocalDate
) : State {
    data object InitialState: HomeState(
        selectedDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    )

    data class Loaded(
        override val selectedDate: LocalDate,
        val balances: List<BalanceUiModel>,
        /** Active rules whose occurrence for today is present in the ledger. */
        val dueRecurringToday: List<RecurringTransactionDomainModel> = emptyList()
    ) : HomeState(
        selectedDate = selectedDate
    ) {
        data class BalanceUiModel(
            val yearMonth: YearMonth,
            val balance: Double,
            val expense: Double,
            val income: Double,
            val transactions: Map<LocalDate, List<TransactionDomainModel>>
        )
    }
}
