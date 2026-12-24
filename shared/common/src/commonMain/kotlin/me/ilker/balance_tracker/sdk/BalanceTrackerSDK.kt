package me.ilker.balance_tracker.sdk

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import me.ilker.balance_tracker.sync.LinkedDevice
import me.ilker.balance_tracker.sync.SyncImportResult
import me.ilker.balance_tracker.sync.SyncSnapshot

interface BalanceTrackerSDK {
    val transactions: Flow<List<TransactionDomainModel>>

    /** The overall spending limit for each month that has one. */
    val budgets: Flow<List<BudgetDomainModel>>

    /** Recurring-transaction rules that have not been deleted, including rules received from peers. */
    val recurringTransactions: Flow<List<RecurringTransactionDomainModel>>

    @Throws(Exception::class)
    suspend fun addRecurringTransaction(
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ): Long

    /**
     * Edits a rule owned by this device. Existing generated transactions stay untouched; the
     * edited amount and schedule apply to occurrences from today onward.
     */
    suspend fun editRecurringTransaction(
        id: Long,
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ): Long

    /**
     * Pauses or resumes a rule owned by this device. Resuming skips occurrences missed while
     * paused unless [catchUpMissed] is true, and materializes any occurrences due today or later.
     * Returns the number of rows changed.
     */
    suspend fun setRecurringTransactionPaused(
        id: Long,
        paused: Boolean,
        catchUpMissed: Boolean = false
    ): Long

    /** Soft-deletes a rule owned by this device. Returns the number of rows changed. */
    suspend fun deleteRecurringTransaction(id: Long): Long

    /** Undoes [deleteRecurringTransaction] while the rule is still a local tombstone. */
    suspend fun restoreRecurringTransaction(id: Long): Long

    /**
     * Soft-deletes a generated transaction together with its recurring rule, stopping the series
     * while leaving past occurrences in place. Returns the number of transaction rows deleted.
     */
    suspend fun deleteRecurringTransactionAndFuture(transactionId: Long): Long

    /** Undoes [deleteRecurringTransactionAndFuture], restoring both the occurrence and rule. */
    suspend fun restoreRecurringTransactionAndFuture(transactionId: Long): Long

    /**
     * Materializes every due occurrence of this device's active rules into ordinary transactions,
     * returning how many were added.
     */
    suspend fun materializeRecurringTransactions(): Int

    /** Stable id for this installation, used as the merge tiebreak and to identify a peer. */
    suspend fun deviceId(): String

    suspend fun getTransactionById(id: Long): TransactionDomainModel?

    @Throws(Exception::class)
    suspend fun getTransactions(): List<TransactionDomainModel>

    @Throws(Exception::class)
    suspend fun addTransaction(
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ): Long

    @Throws(Exception::class)
    suspend fun editTransaction(
        id: Long,
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ): Long

    /**
     * Sets the overall spending limit for [yearMonth]. An [amount] of zero clears the limit and is
     * synced as such.
     */
    @Throws(Exception::class)
    suspend fun setBudget(
        yearMonth: YearMonth,
        amount: Double
    )

    suspend fun deleteTransaction(
        id: Long
    ): Long

    /** Undoes a single transaction soft delete or skipped recurring occurrence. */
    suspend fun restoreTransaction(id: Long): Long

    /**
     * Adds rows read from an external source, such as a CSV file.
     *
     * Rows that exactly match an existing live transaction are skipped, so importing the same file
     * twice does not duplicate the ledger. Imported rows belong to this device and can be edited here.
     */
    @Throws(Exception::class)
    suspend fun importTransactions(transactions: List<NewTransaction>): ImportTransactionsResult

    /**
     * The live-sync payload for this device: only transactions this device created, including local
     * tombstones, changed after [sinceVersion]. Pass zero for the whole authored ledger.
     *
     * [sinceVersion] is the highest version of this device's records the peer has already applied.
     * Modifications and soft deletes are included because both bump the version.
     */
    suspend fun exportSyncSnapshot(sinceVersion: Long = 0): SyncSnapshot

    /**
     * The highest version of the peer's own records this device has already applied.
     *
     * Advertised to the peer so it can send a delta instead of the whole ledger. Zero when nothing
     * has been applied yet, which makes the next sync a full one.
     */
    suspend fun appliedPeerVersion(): Long

    /**
     * Merges the peer's snapshot and advances [appliedPeerVersion] to the highest record it contains.
     * Only rows authored by the peer are accepted; an echo of one of our rows, or a row owned by a
     * third device, is ignored.
     */
    @Throws(Exception::class)
    suspend fun importSyncSnapshot(snapshot: SyncSnapshot): SyncImportResult

    /**
     * The whole local ledger, including rows received from the peer. For an explicit backup/restore
     * flow; the Bluetooth and sync-code paths use [exportSyncSnapshot] instead.
     */
    suspend fun exportBackupSnapshot(): SyncSnapshot

    /**
     * Restores a full backup. On a new install, rows created by the backup's device are adopted by
     * this installation so they stay editable.
     */
    @Throws(Exception::class)
    suspend fun importBackupSnapshot(snapshot: SyncSnapshot): SyncImportResult

    /** Stored shared secret for the paired device, or null when nothing is paired yet. */
    suspend fun getPairingSecret(): ByteArray?

    /**
     * The paired device as last seen, or null when nothing is paired yet. [fingerprint] lets both
     * users confirm an approval prompt refers to the device in their hand.
     */
    suspend fun getLinkedDevice(): LinkedDevice?

    suspend fun savePairingSecret(secret: ByteArray, linkedDevice: LinkedDevice?)

    /** When the paired devices last completed a sync, as epoch milliseconds, or null if never. */
    suspend fun lastSyncedAt(): Long?

    /** Records a completed sync with the paired device. */
    suspend fun markSynced(at: Long)

    suspend fun clearPairingSecret()

    /** Name this device publishes to nearby peers; empty until the user picks one. */
    suspend fun deviceAlias(): String

    suspend fun saveDeviceAlias(alias: String)
}