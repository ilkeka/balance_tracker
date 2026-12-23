package me.ilker.balance_tracker.sdk

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecurringTransactionTest {

    private fun rule(
        frequency: RecurringFrequency = RecurringFrequency.Monthly,
        startDate: LocalDate = LocalDate(2026, 1, 31),
        endDate: LocalDate? = null
    ) = RecurringTransactionDomainModel(
        id = 1,
        amount = 10.0,
        type = TransactionType.Expense,
        category = TransactionCategory.Predefined.Other,
        description = null,
        frequency = frequency,
        startDate = startDate,
        endDate = endDate,
        isPaused = false,
        originId = "device"
    )

    @Test
    fun monthlyRuleKeepsTheAnchorDayAfterShortMonths() {
        val occurrences = rule().occurrencesUntil(until = LocalDate(2026, 4, 30))

        assertEquals(
            listOf(
                LocalDate(2026, 1, 31),
                LocalDate(2026, 2, 28),
                LocalDate(2026, 3, 31),
                LocalDate(2026, 4, 30)
            ),
            occurrences
        )
    }

    @Test
    fun dailyWeeklyAndYearlyStepUseTheStartDateAsAnchor() {
        val start = LocalDate(2026, 3, 1)

        assertEquals(
            listOf(LocalDate(2026, 3, 1), LocalDate(2026, 3, 2), LocalDate(2026, 3, 3)),
            rule(frequency = RecurringFrequency.Daily, startDate = start)
                .occurrencesUntil(until = LocalDate(2026, 3, 3))
        )
        assertEquals(
            listOf(LocalDate(2026, 3, 1), LocalDate(2026, 3, 8)),
            rule(frequency = RecurringFrequency.Weekly, startDate = start)
                .occurrencesUntil(until = LocalDate(2026, 3, 10))
        )
        assertEquals(
            listOf(LocalDate(2024, 2, 29), LocalDate(2025, 2, 28), LocalDate(2026, 2, 28)),
            rule(frequency = RecurringFrequency.Yearly, startDate = LocalDate(2024, 2, 29))
                .occurrencesUntil(until = LocalDate(2026, 3, 1))
        )
    }

    @Test
    fun noOccurrencesBeforeTheStartDate() {
        assertTrue(rule(startDate = LocalDate(2026, 5, 1)).occurrencesUntil(until = LocalDate(2026, 4, 30)).isEmpty())
    }

    @Test
    fun endDateIsInclusive() {
        val occurrences = rule(endDate = LocalDate(2026, 3, 31))
            .occurrencesUntil(until = LocalDate(2026, 6, 30))

        assertEquals(
            listOf(LocalDate(2026, 1, 31), LocalDate(2026, 2, 28), LocalDate(2026, 3, 31)),
            occurrences
        )
    }

    @Test
    fun limitCapsVeryOldRules() {
        val rule = rule(frequency = RecurringFrequency.Daily, startDate = LocalDate(2026, 1, 1))

        val occurrences = rule.occurrencesUntil(until = LocalDate(2026, 12, 31), limit = 5)

        assertEquals(5, occurrences.size)
    }

    @Test
    fun pagesContinueAfterTheLimit() {
        val rule = rule(frequency = RecurringFrequency.Daily, startDate = LocalDate(2026, 1, 1))

        val firstPage = rule.occurrencesUntil(until = LocalDate(2026, 1, 5), limit = 3)
        val secondPage = rule.occurrencesUntil(
            until = LocalDate(2026, 1, 5),
            startIndex = firstPage.size,
            limit = 3
        )

        assertEquals(
            listOf(LocalDate(2026, 1, 1), LocalDate(2026, 1, 2), LocalDate(2026, 1, 3)),
            firstPage
        )
        assertEquals(
            listOf(LocalDate(2026, 1, 4), LocalDate(2026, 1, 5)),
            secondPage
        )
    }

    @Test
    fun nextOccurrenceSkipsPastDatesAndStopsAtTheEndDate() {
        val monthly = rule()

        assertEquals(LocalDate(2026, 1, 31), monthly.nextOccurrenceOnOrAfter(LocalDate(2026, 1, 1)))
        assertEquals(LocalDate(2026, 3, 31), monthly.nextOccurrenceOnOrAfter(LocalDate(2026, 3, 1)))
        assertNull(rule(endDate = LocalDate(2026, 2, 28)).nextOccurrenceOnOrAfter(LocalDate(2026, 3, 1)))
    }
}
