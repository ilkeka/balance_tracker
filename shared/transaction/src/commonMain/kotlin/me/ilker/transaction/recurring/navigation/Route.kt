package me.ilker.transaction.recurring.navigation

import kotlinx.serialization.Serializable
import me.ilker.core.Route

@Serializable
data object RecurringTransactions : Route

@Serializable
data object AddRecurringTransaction : Route
