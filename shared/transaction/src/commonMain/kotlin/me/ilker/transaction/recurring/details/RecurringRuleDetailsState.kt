package me.ilker.transaction.recurring.details

import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.core.State

sealed interface RecurringRuleDetailsState : State {
    data object InitialState : RecurringRuleDetailsState

    data class Loaded(
        val rule: RecurringTransactionDomainModel,
        /** False when the rule was authored on the paired device. */
        val isOwned: Boolean,
        /** Next scheduled date, or null while paused or after the rule has ended. */
        val nextOccurrence: LocalDate?,
        /** True when pausing skipped at least one occurrence that could still be caught up. */
        val hasMissedOccurrences: Boolean = false,
        val isPausedChanging: Boolean = false,
        val isDeleting: Boolean = false,
        /** True while the deletion snackbar is waiting for a possible undo. */
        val isAwaitingUndo: Boolean = false
    ) : RecurringRuleDetailsState
}
