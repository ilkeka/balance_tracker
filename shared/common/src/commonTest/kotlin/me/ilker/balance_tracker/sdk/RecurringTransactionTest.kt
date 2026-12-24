package me.ilker.balance_tracker.sdk

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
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

    @Test
    fun occurrencesAfterStartsStrictlyAfterTheCursor() {
        val monthly = rule()

        assertEquals(
            listOf(LocalDate(2026, 2, 28), LocalDate(2026, 3, 31)),
            monthly.occurrencesAfter(
                after = LocalDate(2026, 1, 31),
                until = LocalDate(2026, 3, 31)
            )
        )
        assertEquals(
            listOf(LocalDate(2026, 3, 31)),
            monthly.occurrencesAfter(
                after = LocalDate(2026, 2, 28),
                until = LocalDate(2026, 3, 31),
                limit = 1
            )
        )
        assertTrue(monthly.occurrencesAfter(after = LocalDate(2026, 4, 30), until = LocalDate(2026, 4, 30)).isEmpty())
    }

    @Test
    fun missedOccurrencesCheckUsesTheCursor() {
        assertTrue(rule(startDate = LocalDate(2026, 1, 1)).hasMissedOccurrencesBefore(LocalDate(2026, 1, 2)))
        assertTrue(!rule(startDate = LocalDate(2026, 1, 1), endDate = LocalDate(2026, 1, 1)).hasMissedOccurrencesBefore(LocalDate(2026, 1, 1)))

        val alreadyProcessed = rule(
            frequency = RecurringFrequency.Daily,
            startDate = LocalDate(2026, 1, 1),
            endDate = null
        ).copy(
            lastMaterializedOn = LocalDate(2026, 1, 1)
        )
        assertTrue(!alreadyProcessed.hasMissedOccurrencesBefore(LocalDate(2026, 1, 2)))
        assertTrue(alreadyProcessed.hasMissedOccurrencesBefore(LocalDate(2026, 1, 3)))
    }

    @Test
    fun firstIndexAfterUsesBinarySearchOnOldRules() {
        val oldDaily = rule(
            frequency = RecurringFrequency.Daily,
            startDate = LocalDate(2000, 1, 1)
        )
        val after = LocalDate(2026, 1, 1)

        assertEquals(1, oldDaily.firstOccurrenceIndexAfter(after) - oldDaily.firstOccurrenceIndexAfter(after.minus(1, kotlinx.datetime.DateTimeUnit.DAY)))
        assertEquals(LocalDate(2026, 1, 2), oldDaily.occurrenceAt(oldDaily.firstOccurrenceIndexAfter(after)))
    }

    @Test
    fun recurringDueTodayNeedsAnActiveRuleAndItsLiveGeneratedRow() {
        val today = LocalDate(2026, 1, 31)
        val active = rule().copy(syncId = "rule-1")
        val paused = rule().copy(syncId = "rule-2", isPaused = true)
        val ended = rule(endDate = LocalDate(2026, 1, 30)).copy(syncId = "rule-3")
        val future = rule(startDate = LocalDate(2026, 2, 1)).copy(syncId = "rule-4")

        fun generated(ruleSyncId: String, occurrence: LocalDate = today) = TransactionDomainModel(
            id = 1,
            amount = 10.0,
            dateTime = occurrence.toDayMonthYearString(),
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.Other,
            description = null,
            originId = "device",
            recurringRuleSyncId = ruleSyncId,
            recurringOccurrenceDate = occurrence
        )

        val rules = listOf(active, paused, ended, future)
        assertEquals(
            listOf(active),
            recurringDueToday(
                rules = rules,
                transactions = listOf(generated("rule-1")),
                today = today
            )
        )

        // A skipped/deleted row or one from another occurrence cannot keep the reminder alive.
        assertTrue(recurringDueToday(rules, transactions = emptyList(), today = today).isEmpty())
        assertTrue(
            recurringDueToday(
                rules = rules,
                transactions = listOf(generated("rule-1", occurrence = LocalDate(2026, 1, 30))),
                today = today
            ).isEmpty()
        )
        assertTrue(
            recurringDueToday(
                rules = listOf(paused, ended, future),
                transactions = listOf(generated("rule-2"), generated("rule-3"), generated("rule-4")),
                today = today
            ).isEmpty()
        )
    }
}
