package me.ilker.transaction.add

import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.core.State

sealed interface AddTransactionState : State {
    data class InitialState(
        /** True while the add request is in flight; keeps the CTA from submitting twice. */
        val isSubmitting: Boolean = false,
        /** Custom categories already used by transactions; offered as chips and kept unique. */
        val customCategories: List<TransactionCategory.Custom> = emptyList()
    ) : AddTransactionState
}
