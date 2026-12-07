package me.ilker.transaction.search

import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

class TransactionSearchTest {
    private val today = LocalDate(year = 2026, month = 12, day = 7)
    private val categoryLabel: (TransactionCategory) -> String = { category ->
        when (category) {
            TransactionCategory.Predefined.PersonalCare -> "Personal care"
            TransactionCategory.Predefined.Grocery -> "Grocery"
            TransactionCategory.Predefined.Salary -> "Salary"
            TransactionCategory.Predefined.RentMortgage -> "Rent/Mortgage"
            else -> category.value.replace('_', ' ')
        }
    }

    @Test
    fun filtersByDescriptionAndCategoryLabel() {
        val transactions = listOf(
            transaction(id = 1, description = "Weekly groceries"),
            transaction(
                id = 2,
                category = TransactionCategory.Predefined.PersonalCare,
                description = "Haircut"
            ),
            transaction(id = 3, description = "Coffee")
        )

        assertEquals(
            expected = listOf(1L),
            actual = filterTransactions(
                transactions = transactions,
                criteria = SearchCriteria(query = "GROC"),
                today = today,
                categoryLabel = categoryLabel
            ).map { transaction -> transaction.id }
        )

        assertEquals(
            expected = listOf(2L),
            actual = filterTransactions(
                transactions = transactions,
                criteria = SearchCriteria(query = "personal care"),
                today = today,
                categoryLabel = categoryLabel
            ).map { transaction -> transaction.id }
        )
    }

    @Test
    fun filtersByTypeAndCategory() {
        val transactions = listOf(
            transaction(
                id = 1,
                type = TransactionType.Expense,
                category = TransactionCategory.Predefined.Grocery
            ),
            transaction(
                id = 2,
                type = TransactionType.Income,
                category = TransactionCategory.Predefined.Salary
            ),
            transaction(
                id = 3,
                type = TransactionType.Expense,
                category = TransactionCategory.Predefined.RentMortgage
            )
        )

        assertEquals(
            expected = listOf(3L, 1L),
            actual = filterTransactions(
                transactions = transactions,
                criteria = SearchCriteria(type = TransactionType.Expense),
                today = today,
                categoryLabel = categoryLabel
            ).map { transaction -> transaction.id }
        )

        assertEquals(
            expected = listOf(2L),
            actual = filterTransactions(
                transactions = transactions,
                criteria = SearchCriteria(
                    type = TransactionType.Income,
                    category = TransactionCategory.Predefined.Salary
                ),
                today = today,
                categoryLabel = categoryLabel
            ).map { transaction -> transaction.id }
        )
    }

    @Test
    fun filtersByPeriod() {
        val transactions = listOf(
            transaction(id = 1, dateTime = "07/12/2026"),
            transaction(id = 2, dateTime = "07/11/2026"),
            transaction(id = 3, dateTime = "07/01/2026"),
            transaction(id = 4, dateTime = "07/12/2025")
        )

        assertEquals(
            expected = listOf(1L),
            actual = search(transactions, SearchPeriod.ThisMonth).map { transaction -> transaction.id }
        )
        assertEquals(
            expected = listOf(2L),
            actual = search(transactions, SearchPeriod.LastMonth).map { transaction -> transaction.id }
        )
        assertEquals(
            expected = listOf(1L, 2L, 3L),
            actual = search(transactions, SearchPeriod.ThisYear).map { transaction -> transaction.id }
        )
    }

    @Test
    fun matchesAmountAndDateText() {
        val transactions = listOf(
            transaction(id = 1, amount = 12.5, dateTime = "07/12/2026"),
            transaction(id = 2, amount = 20.0, dateTime = "06/12/2026")
        )

        assertEquals(
            expected = listOf(1L),
            actual = filterTransactions(
                transactions = transactions,
                criteria = SearchCriteria(query = "12.5"),
                today = today,
                categoryLabel = categoryLabel
            ).map { transaction -> transaction.id }
        )

        assertEquals(
            expected = listOf(1L, 2L),
            actual = filterTransactions(
                transactions = transactions,
                criteria = SearchCriteria(query = "2026"),
                today = today,
                categoryLabel = categoryLabel
            ).map { transaction -> transaction.id }
        )
    }

    @Test
    fun sortsNewestFirstAndGroupsByDate() {
        val transactions = listOf(
            transaction(id = 1, dateTime = "01/12/2026"),
            transaction(id = 2, dateTime = "07/12/2026"),
            transaction(id = 3, dateTime = "07/12/2026"),
            transaction(id = 4, dateTime = "06/11/2026")
        )

        val results = filterTransactions(
            transactions = transactions,
            criteria = SearchCriteria(),
            today = today,
            categoryLabel = categoryLabel
        )

        assertEquals(
            expected = listOf(3L, 2L, 1L, 4L),
            actual = results.map { transaction -> transaction.id }
        )

        val sections = results.toSearchSections()

        assertEquals(
            expected = listOf(
                LocalDate(year = 2026, month = 12, day = 7),
                LocalDate(year = 2026, month = 12, day = 1),
                LocalDate(year = 2026, month = 11, day = 6)
            ),
            actual = sections.map { section -> section.date }
        )
        assertEquals(
            expected = listOf(2, 1, 1),
            actual = sections.map { section -> section.transactions.size }
        )
    }

    private fun search(
        transactions: List<TransactionDomainModel>,
        period: SearchPeriod
    ) = filterTransactions(
        transactions = transactions,
        criteria = SearchCriteria(period = period),
        today = today,
        categoryLabel = categoryLabel
    )

    private fun transaction(
        id: Long,
        amount: Double = 10.0,
        dateTime: String = "07/12/2026",
        type: TransactionType = TransactionType.Expense,
        category: TransactionCategory = TransactionCategory.Predefined.Other,
        description: String? = null
    ) = TransactionDomainModel(
        id = id,
        amount = amount,
        dateTime = dateTime,
        type = type,
        category = category,
        description = description,
        originId = "test-device"
    )
}
