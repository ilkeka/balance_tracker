package me.ilker.balance_tracker.sdk

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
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
 *
 * [lastMaterializedOn] is the last occurrence date this rule has already considered. A null cursor
 * means the rule has never run. Advancing the cursor (instead of rescanning from the start date on
 * every pass) keeps very old rules cheap and lets pause/resume deliberately skip missed dates.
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
    val originId: String,
    /** Stable cross-device identity, used to link generated transactions back to this rule. */
    val syncId: String = "",
    val lastMaterializedOn: LocalDate? = null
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
): List<LocalDate> = occurrencesAfter(
    after = null,
    until = until,
    startIndex = startIndex,
    limit = limit
)

/**
 * Occurrences strictly after [after] (and no later than [until] or the rule's end date).
 *
 * [startIndex] lets callers page through a very long schedule without rescanning earlier pages.
 * When [after] is set the first visited index is found by binary search over the monotonic
 * occurrence dates, so a rule that has been running for years costs the same as a fresh one.
 */
fun RecurringTransactionDomainModel.occurrencesAfter(
    after: LocalDate?,
    until: LocalDate,
    startIndex: Int = 0,
    limit: Int = DefaultOccurrenceLimit
): List<LocalDate> {
    if (startDate > until) return emptyList()

    val firstIndex = after?.let(::firstOccurrenceIndexAfter) ?: 0
    var index = maxOf(startIndex, firstIndex)
    val occurrences = mutableListOf<LocalDate>()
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
 * True when at least one scheduled occurrence falls before [today] and has not been considered yet.
 * Used to offer an explicit catch-up after resuming a paused rule.
 */
fun RecurringTransactionDomainModel.hasMissedOccurrencesBefore(today: LocalDate): Boolean {
    val until = today.minus(1, DateTimeUnit.DAY)
    if (until < startDate) return false
    return occurrencesAfter(
        after = lastMaterializedOn,
        until = until,
        limit = 1
    ).isNotEmpty()
}

/**
 * The first occurrence on or after [from], or null when the rule has ended.
 *
 * A paused rule still reports its schedule here; callers decide whether it will actually run.
 */
fun RecurringTransactionDomainModel.nextOccurrenceOnOrAfter(from: LocalDate): LocalDate? {
    val end = endDate
    if (end != null && from > end) return null

    // Start the scan at the first schedule date on or after `from` rather than walking an old
    // rule's full history.
    var index = if (from > startDate) firstOccurrenceIndexAfter(from.minus(1, DateTimeUnit.DAY)) else 0
    while (true) {
        val date = occurrenceAt(index)
        if (date >= from) {
            return if (end == null || date <= end) date else null
        }
        index++
    }
}

/**
 * Active rules that already produced a live transaction for [today].
 *
 * A skipped occurrence is no longer live, paused and ended rules do not run, and a rule received
 * from another device only counts once its generated row has arrived. Callers can use this for a
 * due-today reminder that always matches what is actually in the ledger.
 */
fun recurringDueToday(
    rules: List<RecurringTransactionDomainModel>,
    transactions: List<TransactionDomainModel>,
    today: LocalDate
): List<RecurringTransactionDomainModel> {
    val generatedRuleIds = transactions
        .asSequence()
        .filter { transaction -> transaction.recurringOccurrenceDate == today }
        .mapNotNull { transaction -> transaction.recurringRuleSyncId }
        .toSet()
    return rules.filter { rule ->
        !rule.isPaused &&
            rule.syncId in generatedRuleIds &&
            rule.nextOccurrenceOnOrAfter(today) == today
    }
}

/**
 * Index of the first occurrence strictly after [after].
 *
 * Occurrence dates are strictly increasing, so a binary search over the possible index range does
 * not need to walk the rule's history from its start date.
 */
fun RecurringTransactionDomainModel.firstOccurrenceIndexAfter(after: LocalDate): Int {
    if (after < startDate) return 0

    // Daily rules advance one day per index, so the number of elapsed days is an upper bound for
    // every frequency and is also the exact next index for the daily case.
    val daysAfterStart = (after.toEpochDays() - startDate.toEpochDays()).toLong()
    val upper = (daysAfterStart + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    var low = 0
    var high = upper
    while (low < high) {
        val mid = low + (high - low) / 2
        if (occurrenceAt(mid) <= after) {
            low = mid + 1
        } else {
            high = mid
        }
    }
    return low
}

const val DefaultOccurrenceLimit = 10_000
