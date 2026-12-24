package me.ilker.transaction.recurring.details

import me.ilker.core.SideEffect

sealed interface RecurringRuleDetailsSideEffect : SideEffect {
    data class Deleted(
        val id: Long,
        val text: String
    ) : RecurringRuleDetailsSideEffect

    data class Restored(
        val text: String
    ) : RecurringRuleDetailsSideEffect

    data object Back : RecurringRuleDetailsSideEffect
}
