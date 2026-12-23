package me.ilker.transaction.recurring

import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.core.Intent
import me.ilker.core.State
import me.ilker.core.SideEffect
import kotlinx.datetime.LocalDate

sealed interface AddRecurringState : State {
    data class InitialState(
        /** True while the add request is in flight; keeps the CTA from submitting twice. */
        val isSubmitting: Boolean = false,
        /** Custom categories already used by transactions; offered as chips and kept unique. */
        val customCategories: List<TransactionCategory.Custom> = emptyList()
    ) : AddRecurringState
}

sealed interface AddRecurringIntent : Intent {
    data class Add(
        val amount: Double,
        val type: TransactionType,
        val category: TransactionCategory,
        val description: String?,
        val frequency: RecurringFrequency,
        val startDate: LocalDate,
        val endDate: LocalDate?
    ) : AddRecurringIntent
}

sealed interface AddRecurringSideEffect : SideEffect {
    data class Feedback(
        val text: String
    ) : AddRecurringSideEffect

    data object Back : AddRecurringSideEffect
}
