package me.ilker.transaction.search

import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.core.Intent

sealed interface SearchIntent : Intent {
    data class SetQuery(
        val query: String
    ) : SearchIntent

    data class SetTypeFilter(
        val type: TransactionType?
    ) : SearchIntent

    data class SetCategoryFilter(
        val category: TransactionCategory?
    ) : SearchIntent

    data class SetPeriodFilter(
        val period: SearchPeriod
    ) : SearchIntent

    data object ClearFilters : SearchIntent
}
