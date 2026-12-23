package me.ilker.transaction.recurring

import me.ilker.core.Intent

sealed interface RecurringTransactionsIntent : Intent {
    data class SetPaused(
        val id: Long,
        val paused: Boolean
    ) : RecurringTransactionsIntent

    data class Delete(
        val id: Long
    ) : RecurringTransactionsIntent
}
