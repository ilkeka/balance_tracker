package me.ilker.balance_tracker.sdk

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

@Serializable
enum class RecurringFrequency {
    Daily,
    Weekly,
    Monthly,
    Yearly
}

/**
 * A template that adds a transaction on a repeating schedule.
 *
 * Only the device named by [originId] may change or delete the rule, and only that device
 * materializes its due occurrences into the ledger. Generated transactions are ordinary
 * transactions that sync like any other row.
 */
data class RecurringTransactionDomainModel(
    val id: Long,
    val amount: Double,
    val type: TransactionType,
    val category: TransactionCategory,
    val description: String?,
    val frequency: RecurringFrequency,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val isPaused: Boolean,
    val originId: String
)

/**
 * Date of occurrence number [index] (zero-based), counted from [RecurringTransactionDomainModel.startDate].
 *
 * Each occurrence is computed from the anchor date rather than by stepping from the previous one, so
 * a monthly rule starting on the 31st still lands on the 31st in longer months after clamping to the
 * end of a shorter one.
 */
fun RecurringTransactionDomainModel.occurrenceAt(index: Int): LocalDate = when (frequency) {
    RecurringFrequency.Daily -> startDate.plus(index, DateTimeUnit.DAY)
    RecurringFrequency.Weekly -> startDate.plus(index * 7, DateTimeUnit.DAY)
    RecurringFrequency.Monthly -> startDate.plus(index, DateTimeUnit.MONTH)
    RecurringFrequency.Yearly -> startDate.plus(index, DateTimeUnit.YEAR)
}

/**
 * Every occurrence that falls on or before [until] and is not past [RecurringTransactionDomainModel.endDate].
 *
 * At most [limit] dates are returned starting at occurrence [startIndex], so a very old daily rule
 * cannot produce an unbounded list while callers that need every date can page through it.
 */
fun RecurringTransactionDomainModel.occurrencesUntil(
    until: LocalDate,
    startIndex: Int = 0,
    limit: Int = DefaultOccurrenceLimit
): List<LocalDate> {
    if (startDate > until) return emptyList()

    val occurrences = mutableListOf<LocalDate>()
    var index = startIndex
    while (occurrences.size < limit) {
        val date = occurrenceAt(index)
        if (date > until) break
        val end = endDate
        if (end != null && date > end) break
        occurrences += date
        index++
    }
    return occurrences
}

/**
 * The first occurrence on or after [from], or null when the rule has ended.
 *
 * A paused rule still reports its schedule here; callers decide whether it will actually run.
 */
fun RecurringTransactionDomainModel.nextOccurrenceOnOrAfter(from: LocalDate): LocalDate? {
    val end = endDate
    if (end != null && from > end) return null

    var index = 0
    while (true) {
        val date = occurrenceAt(index)
        if (date >= from) {
            return if (end == null || date <= end) date else null
        }
        index++
    }
}

const val DefaultOccurrenceLimit = 10_000
