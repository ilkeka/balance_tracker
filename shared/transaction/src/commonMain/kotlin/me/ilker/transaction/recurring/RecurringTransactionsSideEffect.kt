package me.ilker.transaction.recurring

import me.ilker.core.SideEffect

sealed interface RecurringTransactionsSideEffect : SideEffect {
    data class Deleted(
        val id: Long,
        val text: String
    ) : RecurringTransactionsSideEffect

    data class Restored(
        val text: String
    ) : RecurringTransactionsSideEffect
}
