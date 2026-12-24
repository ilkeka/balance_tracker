package me.ilker.transaction.recurring

import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.core.Intent

sealed interface EditRecurringIntent : Intent {
    data class Edit(
        val amount: Double,
        val type: TransactionType,
        val category: TransactionCategory,
        val description: String?,
        val frequency: RecurringFrequency,
        val startDate: LocalDate,
        val endDate: LocalDate?
    ) : EditRecurringIntent
}
