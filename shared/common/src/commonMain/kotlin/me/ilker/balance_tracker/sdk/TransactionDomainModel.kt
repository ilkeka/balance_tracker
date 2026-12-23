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
    val originId: String
)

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
