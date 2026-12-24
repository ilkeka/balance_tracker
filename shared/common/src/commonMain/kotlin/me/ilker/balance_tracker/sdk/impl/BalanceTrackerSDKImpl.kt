package me.ilker.balance_tracker.sdk.impl

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import me.ilker.balance_tracker.database.DB
import me.ilker.balance_tracker.database.DatabaseDriverFactory
import me.ilker.balance_tracker.database.SnapshotMode
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.BudgetDomainModel
import me.ilker.balance_tracker.sdk.ImportTransactionsResult
import me.ilker.balance_tracker.sdk.NewTransaction
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sync.LinkedDevice
import me.ilker.balance_tracker.sync.SyncImportResult
import me.ilker.balance_tracker.sync.SyncSnapshot
import me.ilker.balance_tracker.sync.hexToByteArray
import me.ilker.balance_tracker.sync.hexToString

internal class BalanceTrackerSDKImpl(
    driverFactory: DatabaseDriverFactory
) : BalanceTrackerSDK {
    private val database = DB(driverFactory.createDriver())
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val transactions: Flow<List<TransactionDomainModel>> = database
        .getTransactions()
        
        .asFlow().mapToList(Dispatchers.Default)

    override val budgets: Flow<List<BudgetDomainModel>> = database
        .getBudgets()
        .asFlow()
        .mapToList(Dispatchers.Default)

    override val recurringTransactions: Flow<List<RecurringTransactionDomainModel>> = database
        .getRecurringTransactions()
        .asFlow()
        .mapToList(Dispatchers.Default)

    init {
        // Catch up on rules that came due while the app was closed. The Home screen also asks for
        // this on resume, so a session left open across midnight is covered too.
        appScope.launch {
            runCatching { database.materializeRecurringTransactions() }
        }
    }

    override suspend fun getTransactionById(id: Long): TransactionDomainModel? = database
        .getTransactionById(id = id)
        .executeAsOneOrNull()

    @Throws(Exception::class)
    override suspend fun getTransactions() = database
        .getTransactions()
        .executeAsList()

    override suspend fun addTransaction(
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ) = database.addTransaction(
        amount = amount,
        dateTime = dateTime,
        type = type,
        category = category,
        description = description
    )

    override suspend fun editTransaction(
        id: Long,
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ) = database.editTransaction(
        id = id,
        amount = amount,
        dateTime = dateTime,
        type = type,
        category = category,
        description = description
    )

    override suspend fun deleteTransaction(id: Long) = database.deleteTransaction(id = id)

    override suspend fun restoreTransaction(id: Long) = database.restoreTransaction(id = id)

    override suspend fun addRecurringTransaction(
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ): Long {
        val id = database.addRecurringTransaction(
            amount = amount,
            type = type,
            category = category,
            description = description,
            frequency = frequency,
            startDate = startDate,
            endDate = endDate
        )
        database.materializeRecurringTransactions()
        return id
    }

    override suspend fun editRecurringTransaction(
        id: Long,
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ): Long {
        val changed = database.editRecurringTransaction(
            id = id,
            amount = amount,
            type = type,
            category = category,
            description = description,
            frequency = frequency,
            startDate = startDate,
            endDate = endDate
        )
        if (changed > 0) database.materializeRecurringTransactions()
        return changed
    }

    override suspend fun setRecurringTransactionPaused(
        id: Long,
        paused: Boolean,
        catchUpMissed: Boolean
    ): Long {
        val changed = database.setRecurringTransactionPaused(
            id = id,
            paused = paused,
            catchUpMissed = catchUpMissed
        )
        if (!paused && changed > 0) {
            database.materializeRecurringTransactions()
        }
        return changed
    }

    override suspend fun deleteRecurringTransaction(id: Long): Long =
        database.deleteRecurringTransaction(id = id)

    override suspend fun restoreRecurringTransaction(id: Long): Long =
        database.restoreRecurringTransaction(id = id)

    override suspend fun deleteRecurringTransactionAndFuture(transactionId: Long): Long =
        database.deleteRecurringTransactionAndFuture(transactionId = transactionId)

    override suspend fun restoreRecurringTransactionAndFuture(transactionId: Long): Long =
        database.restoreRecurringTransactionAndFuture(transactionId = transactionId)

    override suspend fun materializeRecurringTransactions(): Int =
        database.materializeRecurringTransactions()

    override suspend fun setBudget(
        yearMonth: YearMonth,
        amount: Double
    ) = database.setBudget(yearMonth = yearMonth, amount = amount)

    override suspend fun importTransactions(transactions: List<NewTransaction>): ImportTransactionsResult =
        database.importTransactions(transactions = transactions)

    override suspend fun deviceId(): String = database.deviceId()

    override suspend fun exportSyncSnapshot(sinceVersion: Long): SyncSnapshot =
        database.exportSnapshot(mode = SnapshotMode.Live, sinceVersion = sinceVersion)

    override suspend fun appliedPeerVersion(): Long = database.appliedPeerVersion()

    override suspend fun importSyncSnapshot(snapshot: SyncSnapshot): SyncImportResult =
        database.importSnapshot(remote = snapshot, mode = SnapshotMode.Live)

    override suspend fun exportBackupSnapshot(): SyncSnapshot =
        database.exportSnapshot(mode = SnapshotMode.Backup)

    override suspend fun importBackupSnapshot(snapshot: SyncSnapshot): SyncImportResult =
        database.importSnapshot(remote = snapshot, mode = SnapshotMode.Backup)

    override suspend fun getPairingSecret(): ByteArray? =
        database.pairing()?.secret?.hexToByteArray()

    override suspend fun getLinkedDevice(): LinkedDevice? = database.pairing()
        ?.let { pairing -> pairing.peerDeviceId?.let { id -> id to pairing } }
        ?.takeIf { (_, pairing) -> pairing.peerFingerprint.isNotEmpty() }
        ?.let { (id, pairing) ->
            LinkedDevice(
                deviceId = id,
                alias = pairing.peerAlias.ifEmpty { LinkedDevice.DefaultAlias },
                fingerprint = pairing.peerFingerprint
            )
        }

    override suspend fun savePairingSecret(secret: ByteArray, linkedDevice: LinkedDevice?) =
        database.savePairing(secret = secret.hexToString(), linkedDevice = linkedDevice)

    override suspend fun lastSyncedAt(): Long? = database.lastSyncedAt()

    override suspend fun markSynced(at: Long) = database.markSynced(at = at)

    override suspend fun clearPairingSecret() = database.clearPairing()

    override suspend fun deviceAlias(): String = database.deviceAlias()

    override suspend fun saveDeviceAlias(alias: String) = database.saveDeviceAlias(alias = alias)
}