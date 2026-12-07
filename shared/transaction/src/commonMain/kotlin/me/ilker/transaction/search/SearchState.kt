package me.ilker.transaction.search

import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.core.State

data class SearchState(
    val query: String = "",
    val typeFilter: TransactionType? = null,
    val categoryFilter: TransactionCategory? = null,
    val periodFilter: SearchPeriod = SearchPeriod.AnyTime,
    val categories: List<TransactionCategory> = emptyList(),
    val sections: List<SearchSection> = emptyList(),
    val resultCount: Int = 0,
    val isLoading: Boolean = true,
    val hasTransactions: Boolean = false
) : State {
    val hasActiveFilters: Boolean
        get() = query.isNotBlank() ||
            typeFilter != null ||
            categoryFilter != null ||
            periodFilter != SearchPeriod.AnyTime
}

data class SearchSection(
    val date: LocalDate,
    val transactions: List<TransactionDomainModel>
)
