package me.ilker.balance_tracker.database

import app.cash.sqldelight.ColumnAdapter
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.db.SqlDriver
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import me.ilker.balance_tracker.Database
import me.ilker.balance_tracker.Pairing
import me.ilker.balance_tracker.RecurringTransaction
import me.ilker.balance_tracker.Transactions
import me.ilker.balance_tracker.sdk.BudgetDomainModel
import me.ilker.balance_tracker.sdk.DefaultOccurrenceLimit
import me.ilker.balance_tracker.sdk.ImportTransactionsResult
import me.ilker.balance_tracker.sdk.NewTransaction
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.occurrencesAfter
import me.ilker.balance_tracker.sdk.parseDayMonthYear
import me.ilker.balance_tracker.sdk.toDayMonthYearString
import me.ilker.balance_tracker.sync.LinkedDevice
import me.ilker.balance_tracker.sync.MergeStats
import me.ilker.balance_tracker.sync.SyncImportResult
import me.ilker.balance_tracker.sync.SyncSnapshot
import me.ilker.balance_tracker.sync.SyncedBudget
import me.ilker.balance_tracker.sync.SyncedRecurringTransaction
import me.ilker.balance_tracker.sync.SyncedTransaction
import me.ilker.balance_tracker.sync.SyncedTransactionComparator
import me.ilker.balance_tracker.sync.generateSyncId
import kotlin.time.Clock

/**
 * What a snapshot is for.
 *
 * [Live] is the device-to-device exchange: each phone contributes only the rows it created.
 * [Backup] is the manual export/import document: it contains the whole local ledger, including
 * rows received from the peer.
 */
internal enum class SnapshotMode {
    Live,
    Backup
}

internal class DB(driver: SqlDriver) {
    private val categoryAdapter = object : ColumnAdapter<TransactionCategory, String> {
        override fun decode(databaseValue: String): TransactionCategory =
            TransactionCategory.fromValue(databaseValue)

        override fun encode(value: TransactionCategory): String = value.value
    }

    private val database = Database(
        driver = driver,
        TransactionsAdapter = Transactions.Adapter(
            typeAdapter = EnumColumnAdapter(),
            categoryAdapter = categoryAdapter
        ),
        RecurringTransactionAdapter = RecurringTransaction.Adapter(
            typeAdapter = EnumColumnAdapter(),
            categoryAdapter = categoryAdapter,
            frequencyAdapter = EnumColumnAdapter()
        )
    )
    private val transactionQueries = database.transactionQueries
    private val budgetQueries = database.budgetQueries
    private val deviceQueries = database.deviceQueries
    private val pairingQueries = database.pairingQueries
    private val recurringQueries = database.recurringTransactionQueries
    private var cachedDeviceId: String? = null

    /**
     * Stable id for this installation, persisted on first use so the tiebreak in
     * [SyncedTransactionComparator] refers to the same device across restarts.
     */
    internal suspend fun deviceId(): String = cachedDeviceId
        ?: database.transactionWithResult { ensureDeviceId() }

    /** Name this device publishes to nearby peers, empty until the user picks one. */
    internal suspend fun deviceAlias(): String = deviceQueries.getDevice().executeAsOneOrNull()?.alias.orEmpty()

    internal suspend fun saveDeviceAlias(alias: String) {
        // Seeding first: the alias lives on the singleton row, so an update before the first deviceId
        // read would match nothing and be silently lost.
        database.transactionWithResult<Unit> {
            ensureDeviceId()
            deviceQueries.setAlias(alias = alias)
        }
    }

    internal suspend fun pairing(): Pairing? = pairingQueries.getPairing().executeAsOneOrNull()

    internal suspend fun savePairing(secret: String, linkedDevice: LinkedDevice?) {
        // Written in two steps rather than with INSERT OR REPLACE: replacing the row would also wipe
        // the last-sync timestamp and the delta cursor that a normal sync updates.
        database.transactionWithResult<Unit> {
            val existing = pairingQueries.getPairing().executeAsOneOrNull()
            if (existing == null) {
                pairingQueries.insertPairing(
                    secret = secret,
                    peerDeviceId = linkedDevice?.deviceId,
                    peerAlias = linkedDevice?.alias.orEmpty(),
                    peerFingerprint = linkedDevice?.fingerprint.orEmpty()
                )
            } else {
                // The cursor describes one peer's ledger. A new secret or a different peer makes it
                // meaningless, so the next sync has to send everything again. Learning the device id
                // of a peer that was paired out of band is not a change: same secret, same ledger.
                val peerChanged = existing.secret != secret ||
                    (existing.peerDeviceId != null &&
                        linkedDevice != null &&
                        existing.peerDeviceId != linkedDevice.deviceId)
                pairingQueries.updatePairing(
                    secret = secret,
                    peerDeviceId = linkedDevice?.deviceId,
                    peerAlias = linkedDevice?.alias.orEmpty(),
                    peerFingerprint = linkedDevice?.fingerprint.orEmpty()
                )
                if (peerChanged) pairingQueries.resetPeerSyncedVersion(version = 0)
            }
        }
    }

    /** How much of the peer's own ledger this device has already applied. */
    internal suspend fun appliedPeerVersion(): Long = pairing()?.peerSyncedVersion ?: 0L

    internal suspend fun lastSyncedAt(): Long? = pairing()?.lastSyncedAt

    internal suspend fun markSynced(at: Long) {
        pairingQueries.markSynced(lastSyncedAt = at)
    }

    internal suspend fun clearPairing() {
        pairingQueries.clearPairing()
    }

    internal fun getTransactionById(id: Long) = transactionQueries
        .getTransaction(id = id) { id, amount, dateTime, type, category, description, originId, recurringRuleSyncId, recurringOccurrenceDate ->
            TransactionDomainModel(
                id = id,
                amount = amount,
                dateTime = dateTime,
                type = type,
                category = category,
                description = description,
                originId = originId,
                recurringRuleSyncId = recurringRuleSyncId,
                recurringOccurrenceDate = recurringOccurrenceDate?.parseDayMonthYear()
            )
        }

    internal fun getTransactions() = transactionQueries
        .getTransactions { id, amount, dateTime, type, category, description, originId, recurringRuleSyncId, recurringOccurrenceDate ->
            TransactionDomainModel(
                id = id,
                amount = amount,
                dateTime = dateTime,
                type = type,
                category = category,
                description = description,
                originId = originId,
                recurringRuleSyncId = recurringRuleSyncId,
                recurringOccurrenceDate = recurringOccurrenceDate?.parseDayMonthYear()
            )
        }

    internal fun getBudgets() = budgetQueries
        .getBudgets { yearMonth, amount ->
            BudgetDomainModel(
                yearMonth = YearMonth.parse(yearMonth),
                amount = amount
            )
        }

    internal fun getRecurringTransactions() = recurringQueries
        .getRecurringTransactions(mapper = ::toRecurringDomainModel)

    internal fun getRecurringTransactionById(id: Long) = recurringQueries
        .getRecurringTransactionById(id = id, mapper = ::toRecurringDomainModel)

    internal suspend fun addRecurringTransaction(
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ): Long = database.transactionWithResult {
        recurringQueries.insertRecurringTransaction(
            amount = amount,
            type = type,
            category = category,
            description = description,
            frequency = frequency,
            startDate = startDate.toDayMonthYearString(),
            endDate = endDate?.toDayMonthYearString(),
            isPaused = 0,
            syncId = generateSyncId(),
            version = nextVersion(),
            originId = ensureDeviceId(),
            isDeleted = 0,
            lastMaterializedOn = null
        )
    }

    /**
     * Pauses or resumes a rule. Resuming normally jumps the cursor to the day before [today], so
     * occurrences missed while paused are skipped and only today/future dates are generated; pass
     * [catchUpMissed] to keep the old cursor and backfill them on the next materialization.
     */
    internal suspend fun setRecurringTransactionPaused(
        id: Long,
        paused: Boolean,
        catchUpMissed: Boolean = false,
        today: LocalDate = currentLocalDate()
    ): Long = database.transactionWithResult {
        val originId = ensureDeviceId()
        val existing = recurringQueries
            .getRecurringTransactionById(id = id, mapper = ::toRecurringDomainModel)
            .executeAsOneOrNull()
        if (existing == null || existing.originId != originId) return@transactionWithResult 0L

        val newCursor = when {
            paused || catchUpMissed -> existing.lastMaterializedOn
            else -> latestCursor(existing.lastMaterializedOn, today.minus(1, DateTimeUnit.DAY))
        }
        recurringQueries.setRecurringPaused(
            isPaused = if (paused) 1 else 0,
            lastMaterializedOn = newCursor?.toDayMonthYearString(),
            version = nextVersion(),
            id = id,
            originId = originId
        )
    }

    /**
     * Edits a rule owned by this device. Already generated transactions are never rewritten and
     * the cursor moves past today so the changed amount/schedule applies to future occurrences.
     */
    internal suspend fun editRecurringTransaction(
        id: Long,
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?,
        today: LocalDate = currentLocalDate()
    ): Long = database.transactionWithResult {
        val originId = ensureDeviceId()
        val existing = recurringQueries
            .getRecurringTransactionById(id = id, mapper = ::toRecurringDomainModel)
            .executeAsOneOrNull()
        if (existing == null || existing.originId != originId) return@transactionWithResult 0L

        val newCursor = latestCursor(existing.lastMaterializedOn, today.minus(1, DateTimeUnit.DAY))
        recurringQueries.editRecurringTransaction(
            amount = amount,
            type = type,
            category = category,
            description = description,
            frequency = frequency,
            startDate = startDate.toDayMonthYearString(),
            endDate = endDate?.toDayMonthYearString(),
            lastMaterializedOn = newCursor.toDayMonthYearString(),
            version = nextVersion(),
            id = id,
            originId = originId
        )
    }

    internal suspend fun deleteRecurringTransaction(id: Long): Long = database.transactionWithResult {
        recurringQueries.softDeleteRecurringTransaction(
            id = id,
            version = nextVersion(),
            originId = ensureDeviceId()
        )
    }

    /** Undoes [deleteRecurringTransaction] for a rule this device authored. */
    internal suspend fun restoreRecurringTransaction(id: Long): Long = database.transactionWithResult {
        recurringQueries.restoreRecurringTransaction(
            id = id,
            version = nextVersion(),
            originId = ensureDeviceId()
        )
    }

    /**
     * Soft-deletes a generated transaction and the recurring rule that produced it, so its series
     * stops without touching past occurrences. Returns the number of transaction rows deleted.
     */
    internal suspend fun deleteRecurringTransactionAndFuture(transactionId: Long): Long =
        database.transactionWithResult {
            val originId = ensureDeviceId()
            val transaction = transactionQueries
                .getTransaction(id = transactionId) { id, amount, dateTime, type, category, description, rowOriginId, recurringRuleSyncId, recurringOccurrenceDate ->
                    TransactionDomainModel(
                        id = id,
                        amount = amount,
                        dateTime = dateTime,
                        type = type,
                        category = category,
                        description = description,
                        originId = rowOriginId,
                        recurringRuleSyncId = recurringRuleSyncId,
                        recurringOccurrenceDate = recurringOccurrenceDate?.parseDayMonthYear()
                    )
                }
                .executeAsOneOrNull()
                ?: return@transactionWithResult 0L
            if (transaction.originId != originId) return@transactionWithResult 0L

            val deleted = transactionQueries.softDeleteTransaction(
                id = transactionId,
                version = nextVersion(),
                originId = originId
            )
            val ruleSyncId = transaction.recurringRuleSyncId
            if (ruleSyncId != null) {
                val ruleId = recurringQueries.getRecurringBySyncId(
                    syncId = ruleSyncId
                ) { id, _, _, _, _, _, _, _, _, _, _, ruleOriginId, isDeleted, _ ->
                    if (isDeleted == 0L && ruleOriginId == originId) id else -1L
                }.executeAsOneOrNull()
                if (ruleId != null && ruleId > 0) {
                    recurringQueries.softDeleteRecurringTransaction(
                        id = ruleId,
                        version = nextVersion(),
                        originId = originId
                    )
                }
            }
            deleted
        }

    /**
     * Adds one ordinary transaction for every occurrence that is due on or before [today].
     *
     * Only rules authored by this device produce rows: the authoring device is the single writer,
     * and its generated transactions then flow to paired devices as normal authored rows. The
     * occurrence's sync id is derived from the rule's sync id and the occurrence date, and a
     * soft-deleted occurrence still occupies that id, so deleting a generated entry does not make
     * the next pass add it again.
     */
    internal suspend fun materializeRecurringTransactions(
        today: LocalDate = currentLocalDate()
    ): Int = database.transactionWithResult {
        val originId = ensureDeviceId()
        val rules = recurringQueries.getActiveAuthoredRecurringTransactions(
            originId = originId
        ) { id, amount, type, category, description, frequency, startDate, endDate, syncId, ruleOriginId, lastMaterializedOn ->
            RecurringRuleToMaterialize(
                syncId = syncId,
                rule = RecurringTransactionDomainModel(
                    id = id,
                    amount = amount,
                    type = type,
                    category = category,
                    description = description,
                    frequency = frequency,
                    startDate = startDate.parseDayMonthYear(),
                    endDate = endDate?.parseDayMonthYear(),
                    isPaused = false,
                    originId = ruleOriginId,
                    syncId = syncId,
                    lastMaterializedOn = lastMaterializedOn?.parseDayMonthYear()
                )
            )
        }.executeAsList()

        var generated = 0
        rules.forEach { entry ->
            var startIndex = 0
            var lastProcessed: LocalDate? = null
            while (true) {
                val occurrences = entry.rule.occurrencesAfter(
                    after = entry.rule.lastMaterializedOn,
                    until = today,
                    startIndex = startIndex,
                    limit = DefaultOccurrenceLimit
                )
                if (occurrences.isEmpty()) break

                occurrences.forEach { occurrence ->
                    val occurrenceSyncId = recurringOccurrenceSyncId(
                        ruleSyncId = entry.syncId,
                        date = occurrence
                    )
                    val alreadyExists = transactionQueries
                        .getTransactionBySyncId(syncId = occurrenceSyncId)
                        .executeAsOneOrNull() != null

                    if (!alreadyExists) {
                        transactionQueries.insertTransaction(
                            amount = entry.rule.amount,
                            dateTime = occurrence.toDayMonthYearString(),
                            type = entry.rule.type,
                            category = entry.rule.category,
                            description = entry.rule.description,
                            syncId = occurrenceSyncId,
                            version = nextVersion(),
                            originId = originId,
                            isDeleted = 0,
                            recurringRuleSyncId = entry.syncId,
                            recurringOccurrenceDate = occurrence.toDayMonthYearString()
                        )
                        generated++
                    }
                }

                lastProcessed = occurrences.last()
                startIndex += occurrences.size
                if (occurrences.size < DefaultOccurrenceLimit) break
            }

            if (lastProcessed != null) {
                recurringQueries.updateRecurringMaterializedCursor(
                    lastMaterializedOn = lastProcessed.toDayMonthYearString(),
                    version = nextVersion(),
                    id = entry.rule.id,
                    originId = originId
                )
            }
        }
        generated
    }

    internal suspend fun setBudget(
        yearMonth: YearMonth,
        amount: Double
    ) {
        database.transactionWithResult<Unit> {
            budgetQueries.insertOrReplaceBudget(
                yearMonth = yearMonth.toString(),
                amount = amount,
                version = nextVersion(),
                originId = ensureDeviceId()
            )
        }
    }

    internal suspend fun addTransaction(
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ): Long = database.transactionWithResult {
        val originId = ensureDeviceId()
        transactionQueries.insertTransaction(
            amount = amount,
            dateTime = dateTime,
            type = type,
            category = category,
            description = description,
            syncId = generateSyncId(),
            version = nextVersion(),
            originId = originId,
            isDeleted = 0,
            recurringRuleSyncId = null,
            recurringOccurrenceDate = null
        )
    }

    internal suspend fun editTransaction(
        id: Long,
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ): Long = database.transactionWithResult {
        // Only the device that created a row may change it. The WHERE clause makes that a data rule,
        // not just a hidden button in the UI.
        transactionQueries.editTransaction(
            amount = amount,
            dateTime = dateTime,
            type = type,
            category = category,
            description = description,
            version = nextVersion(),
            originId = ensureDeviceId(),
            id = id
        )
    }

    /**
     * Adds externally supplied rows, skipping any that exactly match a live transaction.
     *
     * The duplicate check and every insert share one transaction, so importing a file that repeats a
     * row cannot slip a second copy in between the check and the write. New rows are authored here:
     * they get a fresh sync id, the next Lamport version and this device's origin.
     */
    internal suspend fun importTransactions(transactions: List<NewTransaction>): ImportTransactionsResult =
        database.transactionWithResult {
            val originId = ensureDeviceId()
            var imported = 0
            var skipped = 0

            transactions.forEach { transaction ->
                val existing = transactionQueries.getTransactionByContent(
                    amount = transaction.amount,
                    dateTime = transaction.dateTime,
                    type = transaction.type,
                    category = transaction.category,
                    // Rows created through the app store an empty string for a missing description,
                    // while an imported row carries null. The query compares both as the same text.
                    description = transaction.description.orEmpty().trim()
                ).executeAsOneOrNull()

                if (existing != null) {
                    skipped++
                } else {
                    transactionQueries.insertTransaction(
                        amount = transaction.amount,
                        dateTime = transaction.dateTime,
                        type = transaction.type,
                        category = transaction.category,
                        description = transaction.description,
                        syncId = generateSyncId(),
                        version = nextVersion(),
                        originId = originId,
                        isDeleted = 0,
                        recurringRuleSyncId = null,
                        recurringOccurrenceDate = null
                    )
                    imported++
                }
            }

            ImportTransactionsResult(imported = imported, skipped = skipped)
        }

    /**
     * Soft delete. The row stays with a bumped version so the deletion can win a merge on the other
     * device; a hard DELETE would let a stale copy from a not-yet-synced device resurrect it.
     */
    internal suspend fun deleteTransaction(id: Long): Long = database.transactionWithResult {
        transactionQueries.softDeleteTransaction(
            id = id,
            version = nextVersion(),
            originId = ensureDeviceId()
        )
    }

    /** Undoes a single soft delete (or a skipped recurring occurrence). */
    internal suspend fun restoreTransaction(id: Long): Long = database.transactionWithResult {
        transactionQueries.restoreTransaction(
            id = id,
            version = nextVersion(),
            originId = ensureDeviceId()
        )
    }

    /**
     * Undoes [deleteRecurringTransactionAndFuture]: restores the deleted occurrence and, when it
     * was still deleted by that action, the recurring rule that produced it.
     */
    internal suspend fun restoreRecurringTransactionAndFuture(transactionId: Long): Long =
        database.transactionWithResult {
            val originId = ensureDeviceId()
            val link = transactionQueries.getDeletedTransactionLink(id = transactionId) { rowOriginId, ruleSyncId ->
                rowOriginId to ruleSyncId
            }.executeAsOneOrNull() ?: return@transactionWithResult 0L
            if (link.first != originId) return@transactionWithResult 0L

            val restored = transactionQueries.restoreTransaction(
                id = transactionId,
                version = nextVersion(),
                originId = originId
            )
            if (restored == 0L) return@transactionWithResult 0L

            val ruleSyncId = link.second
            if (ruleSyncId != null) {
                val ruleId = recurringQueries.getRecurringBySyncId(
                    syncId = ruleSyncId
                ) { id, _, _, _, _, _, _, _, _, _, _, ruleOriginId, isDeleted, _ ->
                    if (isDeleted == 1L && ruleOriginId == originId) id else -1L
                }.executeAsOneOrNull()
                if (ruleId != null && ruleId > 0) {
                    recurringQueries.restoreRecurringTransaction(
                        id = ruleId,
                        version = nextVersion(),
                        originId = originId
                    )
                }
            }
            restored
        }

    /**
     * The records to hand to another device.
     *
     * [SnapshotMode.Live] sends only rows this device authored, and [sinceVersion] narrows that to
     * the ones the peer has not applied yet: a modification and a soft delete both get a newer
     * version, so the same filter covers inserts, updates and tombstones. Passing zero exports the
     * whole authored ledger, which is what a first sync or a sync code needs.
     *
     * [SnapshotMode.Backup] ignores both and returns the whole local ledger, including received rows.
     */
    internal suspend fun exportSnapshot(
        mode: SnapshotMode = SnapshotMode.Backup,
        sinceVersion: Long = 0
    ): SyncSnapshot = database.transactionWithResult {
        val localDeviceId = ensureDeviceId()

        val transactions = when (mode) {
            SnapshotMode.Live -> transactionQueries.getSyncedTransactionsSince(
                originId = localDeviceId,
                sinceVersion = sinceVersion,
                mapper = ::toSyncedTransactionRow
            ).executeAsList()

            SnapshotMode.Backup -> transactionQueries.getAllSyncedTransactions(
                mapper = ::toSyncedTransactionRow
            ).executeAsList()
        }

        val budgets = when (mode) {
            SnapshotMode.Live -> budgetQueries.getSyncedBudgetsSince(
                sinceVersion = sinceVersion,
                mapper = ::toSyncedBudgetRow
            ).executeAsList()

            SnapshotMode.Backup -> budgetQueries.getSyncedBudgets(
                mapper = ::toSyncedBudgetRow
            ).executeAsList()
        }

        val recurring = when (mode) {
            SnapshotMode.Live -> recurringQueries.getSyncedRecurringTransactionsSince(
                originId = localDeviceId,
                sinceVersion = sinceVersion,
                mapper = ::toSyncedRecurringRow
            ).executeAsList()

            SnapshotMode.Backup -> recurringQueries.getAllSyncedRecurringTransactions(
                mapper = ::toSyncedRecurringRow
            ).executeAsList()
        }

        SyncSnapshot(
            deviceId = localDeviceId,
            transactions = transactions,
            budgets = budgets,
            recurring = recurring
        )
    }

    internal suspend fun importSnapshot(
        remote: SyncSnapshot,
        mode: SnapshotMode = SnapshotMode.Backup
    ): SyncImportResult = database.transactionWithResult {
        val localDeviceId = ensureDeviceId()
        if (mode == SnapshotMode.Live && remote.deviceId == localDeviceId) {
            return@transactionWithResult SyncImportResult.SameDevice
        }

        val peerOnly = mode == SnapshotMode.Live
        val adoptBackupOwner = mode == SnapshotMode.Backup && remote.deviceId != localDeviceId

        var inserted = 0
        var updated = 0
        var unchanged = 0
        var ignored = 0
        var budgetsInserted = 0
        var budgetsUpdated = 0
        var recurringInserted = 0
        var recurringUpdated = 0
        var highestRemoteVersion = 0L
        var highestPeerVersion = 0L

        remote.transactions.forEach { incoming ->
            // Rows from before origin tracking have no owner. In a snapshot they can only have been
            // created on the device that produced it, so attribute them to that device.
            val incomingOrigin = incoming.originId.ifBlank { remote.deviceId }
            val candidate = if (incomingOrigin == incoming.originId) {
                incoming
            } else {
                incoming.copy(originId = incomingOrigin)
            }

            val local = transactionQueries.getTransactionBySyncId(syncId = candidate.syncId)
                .executeAsOneOrNull()
                ?.toSyncedTransaction()

            if (peerOnly) {
                val peerOwnsRow = candidate.originId == remote.deviceId
                val localOwnedByPeer = local?.originId == remote.deviceId
                if (!peerOwnsRow || (local != null && !localOwnedByPeer)) {
                    // The sender is not the author: this is either one of our rows echoed back or
                    // a row from another device. It must not change local state.
                    ignored++
                    return@forEach
                }
            }

            val stored = if (adoptBackupOwner && candidate.originId == remote.deviceId) {
                // A backup restored on a new install keeps its rows editable by adopting them.
                candidate.copy(originId = localDeviceId)
            } else {
                candidate
            }

            val changesRow = when {
                local == null -> true
                adoptBackupOwner && stored.originId != local.originId -> true
                else -> SyncedTransactionComparator.supersedes(candidate = stored, current = local)
            }

            when {
                local == null -> {
                    transactionQueries.insertTransaction(
                        amount = stored.amount,
                        dateTime = stored.dateTime,
                        type = stored.type,
                        category = stored.category,
                        description = stored.description,
                        syncId = stored.syncId,
                        version = stored.version,
                        originId = stored.originId,
                        isDeleted = stored.isDeleted.asFlag(),
                        recurringRuleSyncId = stored.recurringRuleSyncId,
                        recurringOccurrenceDate = stored.recurringOccurrenceDate
                    )
                    inserted++
                }

                changesRow -> {
                    transactionQueries.updateSyncedTransaction(
                        amount = stored.amount,
                        dateTime = stored.dateTime,
                        type = stored.type,
                        category = stored.category,
                        description = stored.description,
                        version = stored.version,
                        originId = stored.originId,
                        isDeleted = stored.isDeleted.asFlag(),
                        syncId = stored.syncId,
                        recurringRuleSyncId = stored.recurringRuleSyncId,
                        recurringOccurrenceDate = stored.recurringOccurrenceDate
                    )
                    updated++
                }

                else -> unchanged++
            }

            if (stored.version > highestRemoteVersion) highestRemoteVersion = stored.version

            // The cursor only describes rows the peer authored. The local copy can be ahead of the
            // payload after an earlier sync, so take whichever is newer; otherwise a stale delta
            // would make the peer think we still need that row.
            if (peerOnly && stored.originId == remote.deviceId) {
                val applied = maxOf(stored.version, local?.version ?: 0L)
                if (applied > highestPeerVersion) highestPeerVersion = applied
            }
        }

        // Recurring rules are authored rows like transactions: only their owner may change them, and
        // the same per-peer version cursor covers them because every local write allocates a version
        // from the shared Lamport counter.
        remote.recurring.forEach { incoming ->
            val incomingOrigin = incoming.originId.ifBlank { remote.deviceId }
            val candidate = if (incomingOrigin == incoming.originId) {
                incoming
            } else {
                incoming.copy(originId = incomingOrigin)
            }

            val local = recurringQueries.getRecurringBySyncId(
                syncId = candidate.syncId,
                mapper = ::toSyncedRecurringRow
            ).executeAsOneOrNull()

            if (peerOnly) {
                val peerOwnsRow = candidate.originId == remote.deviceId
                val localOwnedByPeer = local?.originId == remote.deviceId
                if (!peerOwnsRow || (local != null && !localOwnedByPeer)) {
                    ignored++
                    return@forEach
                }
            }

            val stored = if (adoptBackupOwner && candidate.originId == remote.deviceId) {
                candidate.copy(originId = localDeviceId)
            } else {
                candidate
            }

            val changesRow = when {
                local == null -> true
                adoptBackupOwner && stored.originId != local.originId -> true
                else -> SyncedTransactionComparator.supersedes(candidate = stored, current = local)
            }

            when {
                local == null -> {
                    recurringQueries.insertRecurringTransaction(
                        amount = stored.amount,
                        type = stored.type,
                        category = stored.category,
                        description = stored.description,
                        frequency = stored.frequency,
                        startDate = stored.startDate,
                        endDate = stored.endDate,
                        isPaused = stored.isPaused.asFlag(),
                        syncId = stored.syncId,
                        version = stored.version,
                        originId = stored.originId,
                        isDeleted = stored.isDeleted.asFlag(),
                        lastMaterializedOn = stored.lastMaterializedOn
                    )
                    recurringInserted++
                }

                changesRow -> {
                    recurringQueries.updateSyncedRecurringTransaction(
                        amount = stored.amount,
                        type = stored.type,
                        category = stored.category,
                        description = stored.description,
                        frequency = stored.frequency,
                        startDate = stored.startDate,
                        endDate = stored.endDate,
                        isPaused = stored.isPaused.asFlag(),
                        version = stored.version,
                        originId = stored.originId,
                        isDeleted = stored.isDeleted.asFlag(),
                        syncId = stored.syncId,
                        lastMaterializedOn = stored.lastMaterializedOn
                    )
                    recurringUpdated++
                }

                else -> unchanged++
            }

            if (stored.version > highestRemoteVersion) highestRemoteVersion = stored.version

            if (peerOnly && stored.originId == remote.deviceId) {
                val applied = maxOf(stored.version, local?.version ?: 0L)
                if (applied > highestPeerVersion) highestPeerVersion = applied
            }
        }

        // Budgets are shared settings rather than rows owned by one device, so both devices may
        // update any of them. The Lamport version still decides which copy wins.
        remote.budgets.forEach { incoming ->
            val local = budgetQueries.getBudget(
                yearMonth = incoming.yearMonth
            ) { _, amount, version, originId ->
                SyncedBudget(
                    yearMonth = incoming.yearMonth,
                    amount = amount,
                    version = version,
                    originId = originId
                )
            }.executeAsOneOrNull()

            if (local == null || SyncedTransactionComparator.supersedes(candidate = incoming, current = local)) {
                budgetQueries.insertOrReplaceBudget(
                    yearMonth = incoming.yearMonth,
                    amount = incoming.amount,
                    version = incoming.version,
                    originId = incoming.originId
                )

                if (local == null) budgetsInserted++ else budgetsUpdated++
            }

            if (incoming.version > highestRemoteVersion) highestRemoteVersion = incoming.version

            // Budgets are shared, but a version still belongs to the author that wrote it. A blank
            // origin predates origin tracking and can only have come from the sending device.
            val budgetOrigin = incoming.originId.ifBlank { remote.deviceId }
            if (peerOnly && budgetOrigin == remote.deviceId) {
                // As with transactions, the stored copy may already be ahead of the payload.
                val localPeerVersion = local?.version
                    ?.takeIf { local.originId == remote.deviceId }
                    ?: 0L
                val applied = maxOf(incoming.version, localPeerVersion)
                if (applied > highestPeerVersion) highestPeerVersion = applied
            }
        }

        // Keep our counter ahead of everything we have ever observed, otherwise the next local
        // edit could be assigned a version that loses to a record we just accepted.
        if (highestRemoteVersion > currentLamport()) {
            deviceQueries.setLamport(lamport = highestRemoteVersion)
        }

        // Advance only after every record in the payload has been applied: the merge runs in one
        // transaction, so a failure leaves the cursor where it was and the same delta is sent again.
        if (peerOnly && highestPeerVersion > 0) {
            pairingQueries.advancePeerSyncedVersion(version = highestPeerVersion)
        }

        SyncImportResult.Merged(
            MergeStats(
                inserted = inserted,
                updated = updated,
                unchanged = unchanged,
                ignored = ignored,
                budgetsInserted = budgetsInserted,
                budgetsUpdated = budgetsUpdated,
                recurringInserted = recurringInserted,
                recurringUpdated = recurringUpdated
            )
        )
    }

    private suspend fun currentLamport(): Long = deviceQueries.getDevice().executeAsOneOrNull()?.lamport ?: 0L

    /**
     * Reads the stored device id, seeding it on first use. Runs inside the caller's transaction so
     * the insert cannot race a concurrent first write.
     */
    private suspend fun ensureDeviceId(): String {
        cachedDeviceId?.let { return it }
        val resolved = deviceQueries.getDevice().executeAsOneOrNull()?.deviceId
            ?: generateSyncId().also { generated ->
                deviceQueries.insertDevice(deviceId = generated)
            }
        // Rows created before origin tracking belong to this installation. Filling them here keeps
        // them in the live snapshot without a destructive schema migration.
        transactionQueries.assignOriginIdToUnsetRows(originId = resolved)
        cachedDeviceId = resolved
        return resolved
    }

    /**
     * Allocates the next version for a local write.
     *
     * [ensureDeviceId] runs first because the counter lives in the `Device` row: without it the
     * seeding insert has not happened yet and the `setLamport` update would match no rows, leaving
     * the counter stuck at 0.
     */
    private suspend fun nextVersion(): Long {
        ensureDeviceId()
        val next = currentLamport() + 1
        deviceQueries.setLamport(lamport = next)
        return next
    }

    private fun Transactions.toSyncedTransaction() = SyncedTransaction(
        syncId = syncId,
        amount = amount,
        dateTime = dateTime,
        type = type,
        category = category,
        description = description,
        version = version,
        originId = originId,
        isDeleted = isDeleted != 0L,
        recurringRuleSyncId = recurringRuleSyncId,
        recurringOccurrenceDate = recurringOccurrenceDate
    )

    // Query mappers rather than inline lambdas: the live and backup exports share them, and both
    // shapes are generated from the same table. The id is selected for the row shape but not part of
    // the synced record.
    private fun toSyncedTransactionRow(
        id: Long,
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        syncId: String,
        version: Long,
        originId: String,
        isDeleted: Long,
        recurringRuleSyncId: String?,
        recurringOccurrenceDate: String?
    ) = SyncedTransaction(
        syncId = syncId,
        amount = amount,
        dateTime = dateTime,
        type = type,
        category = category,
        description = description,
        version = version,
        originId = originId,
        isDeleted = isDeleted != 0L,
        recurringRuleSyncId = recurringRuleSyncId,
        recurringOccurrenceDate = recurringOccurrenceDate
    )

    private fun toSyncedBudgetRow(
        yearMonth: String,
        amount: Double,
        version: Long,
        originId: String
    ) = SyncedBudget(
        yearMonth = yearMonth,
        amount = amount,
        version = version,
        originId = originId
    )

    private fun toSyncedRecurringRow(
        id: Long,
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: String,
        endDate: String?,
        isPaused: Long,
        syncId: String,
        version: Long,
        originId: String,
        isDeleted: Long,
        lastMaterializedOn: String?
    ) = SyncedRecurringTransaction(
        syncId = syncId,
        amount = amount,
        type = type,
        category = category,
        description = description,
        frequency = frequency,
        startDate = startDate,
        endDate = endDate,
        isPaused = isPaused != 0L,
        version = version,
        originId = originId,
        isDeleted = isDeleted != 0L,
        lastMaterializedOn = lastMaterializedOn
    )

    private fun toRecurringDomainModel(
        id: Long,
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: String,
        endDate: String?,
        isPaused: Long,
        originId: String,
        lastMaterializedOn: String?,
        syncId: String
    ) = RecurringTransactionDomainModel(
        id = id,
        amount = amount,
        type = type,
        category = category,
        description = description,
        frequency = frequency,
        startDate = startDate.parseDayMonthYear(),
        endDate = endDate?.parseDayMonthYear(),
        isPaused = isPaused != 0L,
        originId = originId,
        syncId = syncId,
        lastMaterializedOn = lastMaterializedOn?.parseDayMonthYear()
    )

    private fun recurringOccurrenceSyncId(ruleSyncId: String, date: LocalDate): String =
        "$ruleSyncId-${date}"

    private fun currentLocalDate(): LocalDate =
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

    private fun Boolean.asFlag(): Long = if (this) 1L else 0L

    private fun latestCursor(current: LocalDate?, candidate: LocalDate): LocalDate =
        if (current != null && current > candidate) current else candidate

    private data class RecurringRuleToMaterialize(
        val syncId: String,
        val rule: RecurringTransactionDomainModel
    )
}