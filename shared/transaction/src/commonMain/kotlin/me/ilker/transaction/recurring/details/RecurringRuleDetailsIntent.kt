package me.ilker.transaction.recurring.details

import me.ilker.core.Intent

sealed interface RecurringRuleDetailsIntent : Intent {
    data class SetPaused(
        val id: Long,
        val paused: Boolean,
        /** When resuming, also backfill occurrences missed while the rule was paused. */
        val catchUpMissed: Boolean = false
    ) : RecurringRuleDetailsIntent

    data class Delete(
        val id: Long
    ) : RecurringRuleDetailsIntent

    /** Restores the rule while the deletion snackbar is still visible. */
    data class UndoDelete(
        val id: Long
    ) : RecurringRuleDetailsIntent
}
