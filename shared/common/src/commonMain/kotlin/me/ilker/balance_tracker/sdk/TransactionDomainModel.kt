package me.ilker.balance_tracker.sdk

import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import kotlinx.datetime.format.char

data class TransactionDomainModel(
    val id: Long,
    val amount: Double,
    val dateTime: String,
    val type: TransactionType,
    val category: TransactionCategory,
    val description: String?,
    /** Device that created this transaction. Only that device may edit or delete it. */
    val originId: String,
    /**
     * Rule that generated this transaction, or null for a manually entered row. The sync id is a
     * stable cross-device link because local row ids differ between devices.
     */
    val recurringRuleSyncId: String? = null,
    /** The occurrence date the rule scheduled, which stays fixed even if the row is edited later. */
    val recurringOccurrenceDate: LocalDate? = null
) {
    val isRecurring: Boolean
        get() = recurringRuleSyncId != null
}

private val DayMonthYearFormat = LocalDate.Format {
    day()
    char('/')
    monthNumber()
    char('/')
    year()
}

/** Formats a date the way transactions persist it: `dd/MM/yyyy`. */
fun LocalDate.toDayMonthYearString(): String = format(DayMonthYearFormat)

/** Parses a persisted `dd/MM/yyyy` date. */
fun String.parseDayMonthYear(): LocalDate = LocalDate.parse(
    input = this,
    format = DayMonthYearFormat
)

fun TransactionDomainModel.getLocalDate() = dateTime.parseDayMonthYear()
