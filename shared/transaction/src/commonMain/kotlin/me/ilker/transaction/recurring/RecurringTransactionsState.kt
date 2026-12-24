package me.ilker.transaction.recurring

import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.core.State

sealed interface RecurringTransactionsState : State {
    data object InitialState : RecurringTransactionsState

    data class Loaded(
        val rules: List<RuleUiModel>
    ) : RecurringTransactionsState {
        data class RuleUiModel(
            val rule: RecurringTransactionDomainModel,
            /** False when the rule was authored on the paired device. */
            val isOwned: Boolean,
            /** Next scheduled date, or null while paused or after the rule has ended. */
            val nextOccurrence: LocalDate?,
            /** True when pausing skipped at least one occurrence that could still be caught up. */
            val hasMissedOccurrences: Boolean = false
        )
    }
}
