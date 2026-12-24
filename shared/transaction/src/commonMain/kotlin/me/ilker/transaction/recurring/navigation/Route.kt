package me.ilker.transaction.recurring.navigation

import kotlinx.serialization.Serializable
import me.ilker.core.Route

@Serializable
data object RecurringTransactions : Route

@Serializable
data object AddRecurringTransaction : Route

@Serializable
data class RecurringRuleDetails(
    val syncId: String
) : Route

@Serializable
data class EditRecurringTransaction(
    val id: Long
) : Route
