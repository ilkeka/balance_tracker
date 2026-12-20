package me.ilker.transaction.edit

import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.core.State

sealed interface EditTransactionState: State {
    data object InitialState : EditTransactionState

    data class TransactionLoadedState(
        val transaction: TransactionDomainModel,
        /** True while a save or delete request is in flight; keeps the CTA from submitting twice. */
        val isSubmitting: Boolean = false,
        /** Custom categories already used by transactions; offered as chips and kept unique. */
        val customCategories: List<TransactionCategory.Custom> = emptyList()
    ): EditTransactionState
}
