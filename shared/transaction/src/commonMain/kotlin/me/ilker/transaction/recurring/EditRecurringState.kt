package me.ilker.transaction.recurring

import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.core.State

sealed interface EditRecurringState : State {
    data object InitialState : EditRecurringState

    data class LoadedState(
        val rule: RecurringTransactionDomainModel,
        val isSubmitting: Boolean = false,
        /** Custom categories already used by transactions; offered as chips and kept unique. */
        val customCategories: List<TransactionCategory.Custom> = emptyList()
    ) : EditRecurringState
}
