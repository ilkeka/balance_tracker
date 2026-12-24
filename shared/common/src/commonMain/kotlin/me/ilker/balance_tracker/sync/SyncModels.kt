package me.ilker.balance_tracker.sync

import kotlinx.serialization.Serializable
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType

/**
 * A transaction plus the metadata required to merge it across devices.
 *
 * [id] is deliberately absent: it is a local rowid and means nothing on another device. [syncId] is
 * the cross-device identity, minted once when the record is created and never changed afterwards.
 * Generated rows also carry the recurring rule's sync id and occurrence date so the link survives
 * sync without depending on local ids.
 */
@Serializable
data class SyncedTransaction(
    val syncId: String,
    val amount: Double,
    val dateTime: String,
    val type: TransactionType,
    val category: TransactionCategory,
    val description: String?,
    val version: Long,
    val originId: String,
    val isDeleted: Boolean,
    val recurringRuleSyncId: String? = null,
    val recurringOccurrenceDate: String? = null
)

/**
 * The overall spending limit for one calendar month, plus the metadata required to merge it across
 * devices.
 *
 * Unlike transactions, budgets are shared settings rather than rows owned by their author: either
 * device may edit any budget. [yearMonth] is the ISO month (`2026-01`). An [amount] of zero means the
 * month has no limit, so clearing one still has a version that can win a merge.
 */
@Serializable
data class SyncedBudget(
    val yearMonth: String,
    val amount: Double,
    val version: Long,
    val originId: String
)

/**
 * A recurring-transaction rule plus the metadata required to merge it across devices.
 *
 * Like transactions, rules are owned by the device that authored them: only [originId] may edit,
 * pause or delete the rule, and only it materializes the rule's occurrences into the ledger.
 * Dates use the persisted `dd/MM/yyyy` format. [lastMaterializedOn] travels with the rule so a
 * restored backup knows how far the series has already been processed.
 */
@Serializable
data class SyncedRecurringTransaction(
    val syncId: String,
    val amount: Double,
    val type: TransactionType,
    val category: TransactionCategory,
    val description: String?,
    val frequency: RecurringFrequency,
    val startDate: String,
    val endDate: String?,
    val isPaused: Boolean,
    val version: Long,
    val originId: String,
    val isDeleted: Boolean,
    val lastMaterializedOn: String? = null
)

/**
 * The transactions, recurring rules and per-month budgets one device contributes to a sync.
 *
 * Each device sends only the transaction rows it created that the peer has not applied yet. Rows
 * received from the peer are stored and shown, but are never echoed back: only their author can
 * change them. Insertions, modifications and soft deletes all bump the record version, so one
 * version cursor captures all three. Budgets are not per-device rows, so each device sends the ones
 * newer than the same cursor; equal versions merge to no change.
 */
@Serializable
data class SyncSnapshot(
    val deviceId: String,
    val transactions: List<SyncedTransaction>,
    val budgets: List<SyncedBudget> = emptyList(),
    val recurring: List<SyncedRecurringTransaction> = emptyList()
)

data class MergeStats(
    val inserted: Int,
    val updated: Int,
    val unchanged: Int,
    /** Rows the sender did not own, so they were deliberately not applied. */
    val ignored: Int = 0,
    val budgetsInserted: Int = 0,
    val budgetsUpdated: Int = 0,
    val recurringInserted: Int = 0,
    val recurringUpdated: Int = 0
) {
    val applied: Int
        get() = inserted + updated + budgetsInserted + budgetsUpdated + recurringInserted + recurringUpdated
}

sealed interface SyncImportResult {
    data class Merged(val stats: MergeStats) : SyncImportResult

    /** The snapshot came from this very device, so there was nothing to merge. */
    data object SameDevice : SyncImportResult
}
