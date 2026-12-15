package me.ilker.transaction.add

import me.ilker.core.State

sealed interface AddTransactionState : State {
    data class InitialState(
        /** True while the add request is in flight; keeps the CTA from submitting twice. */
        val isSubmitting: Boolean = false
    ) : AddTransactionState
}
