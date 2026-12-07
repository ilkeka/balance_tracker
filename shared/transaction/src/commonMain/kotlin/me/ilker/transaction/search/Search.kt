package me.ilker.transaction.search

import kotlinx.datetime.LocalDate
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getLocalDate
import me.ilker.core.extensions.toHumanReadableValue

enum class SearchPeriod {
    AnyTime,
    ThisMonth,
    LastMonth,
    ThisYear
}

internal data class SearchCriteria(
    val query: String = "",
    val type: TransactionType? = null,
    val category: TransactionCategory? = null,
    val period: SearchPeriod = SearchPeriod.AnyTime
)

internal fun filterTransactions(
    transactions: List<TransactionDomainModel>,
    criteria: SearchCriteria,
    today: LocalDate,
    categoryLabel: (TransactionCategory) -> String
): List<TransactionDomainModel> {
    val query = criteria.query.trim().lowercase()

    return transactions
        .asSequence()
        .filter { transaction -> criteria.type == null || transaction.type == criteria.type }
        .filter { transaction -> criteria.category == null || transaction.category == criteria.category }
        .filter { transaction -> criteria.period.includes(date = transaction.getLocalDate(), today = today) }
        .filter { transaction -> transaction.matches(query = query, categoryLabel = categoryLabel) }
        .sortedWith(
            compareByDescending<TransactionDomainModel> { transaction -> transaction.getLocalDate() }
                .thenByDescending { transaction -> transaction.id }
        )
        .toList()
}

private fun SearchPeriod.includes(date: LocalDate, today: LocalDate): Boolean = when (this) {
    SearchPeriod.AnyTime -> true
    SearchPeriod.ThisMonth -> date.yearMonth == today.yearMonth
    SearchPeriod.LastMonth -> date.yearMonth == today.yearMonth.minusMonth()
    SearchPeriod.ThisYear -> date.year == today.year
}

private fun TransactionDomainModel.matches(
    query: String,
    categoryLabel: (TransactionCategory) -> String
): Boolean {
    if (query.isEmpty()) return true

    val date = getLocalDate()

    return listOfNotNull(
        description,
        categoryLabel(category),
        category.value.replace('_', ' '),
        amount.toHumanReadableValue(),
        dateTime,
        date.toString()
    ).any { value -> value.lowercase().contains(query) }
}

internal fun List<TransactionDomainModel>.toSearchSections(): List<SearchSection> =
    groupBy { transaction -> transaction.getLocalDate() }
        .entries
        .sortedByDescending { (date, _) -> date }
        .map { (date, transactions) ->
            SearchSection(
                date = date,
                transactions = transactions
            )
        }
