package me.ilker.transaction.recurring

import me.ilker.core.Intent

sealed interface RecurringTransactionsIntent : Intent {
    data class SetPaused(
        val id: Long,
        val paused: Boolean,
        /** When resuming, also backfill occurrences missed while the rule was paused. */
        val catchUpMissed: Boolean = false
    ) : RecurringTransactionsIntent

    data class Delete(
        val id: Long
    ) : RecurringTransactionsIntent

    /** Restores a rule removed moments ago, while the undo snackbar is still visible. */
    data class UndoDelete(
        val id: Long
    ) : RecurringTransactionsIntent
}
