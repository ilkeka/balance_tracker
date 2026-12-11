package me.ilker.transaction.transactions

import me.ilker.core.Intent

sealed interface TransactionIntent : Intent {
    data class SetBudget(
        val amount: Double
    ) : TransactionIntent

    data object ClearBudget : TransactionIntent
}
