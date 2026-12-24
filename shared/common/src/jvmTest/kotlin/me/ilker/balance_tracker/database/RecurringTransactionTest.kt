package me.ilker.balance_tracker.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.Database
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sync.SyncImportResult
import me.ilker.balance_tracker.sync.SyncedRecurringTransaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RecurringTransactionTest {

    private fun inMemoryDb(): DB = DB(
        JdbcSqliteDriver(
            url = JdbcSqliteDriver.IN_MEMORY,
            schema = Database.Schema.synchronous()
        )
    )

    private suspend fun addMonthlyRule(
        db: DB,
        startDate: LocalDate = LocalDate(2026, 1, 31),
        endDate: LocalDate? = null,
        amount: Double = 100.0
    ): Long = db.addRecurringTransaction(
        amount = amount,
        type = TransactionType.Expense,
        category = TransactionCategory.Predefined.RentMortgage,
        description = "Rent",
        frequency = RecurringFrequency.Monthly,
        startDate = startDate,
        endDate = endDate
    )

    @Test
    fun materializingAddsDueOccurrencesAndIsIdempotent() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db)

        val first = db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31))

        assertEquals(3, first)
        val dates = db.getTransactions().executeAsList().map { it.dateTime }.sorted()
        assertEquals(listOf("28/02/2026", "31/01/2026", "31/03/2026"), dates)

        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 4, 1)))
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 4, 30)))
        assertEquals(4, db.getTransactions().executeAsList().size)
    }

    @Test
    fun futureStartDateGeneratesNothingYet() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db, startDate = LocalDate(2026, 6, 1))

        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 5, 31)))
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 6, 1)))
    }

    @Test
    fun resumingSkipsOccurrencesMissedWhilePaused() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db, startDate = LocalDate(2026, 1, 31))

        db.setRecurringTransactionPaused(id = id, paused = true, today = LocalDate(2026, 3, 31))
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))

        // Default resume starts again from today instead of backfilling Jan through March.
        db.setRecurringTransactionPaused(id = id, paused = false, today = LocalDate(2026, 3, 31))
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))

        val dates = db.getTransactions().executeAsList().map { it.dateTime }
        assertEquals(listOf("31/03/2026"), dates)
    }

    @Test
    fun resumingWithCatchUpBackfillsMissedOccurrences() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db, startDate = LocalDate(2026, 1, 31))

        db.setRecurringTransactionPaused(id = id, paused = true, today = LocalDate(2026, 3, 31))
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))

        db.setRecurringTransactionPaused(
            id = id,
            paused = false,
            catchUpMissed = true,
            today = LocalDate(2026, 3, 31)
        )
        assertEquals(3, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))
    }

    @Test
    fun materializationAdvancesTheCursorAndSkipsPastOccurrences() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db, startDate = LocalDate(2026, 1, 31))

        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        val afterFirst = db.getRecurringTransactionById(id = id).executeAsOneOrNull()
        assertEquals(LocalDate(2026, 1, 31), afterFirst?.lastMaterializedOn)

        val untouchedVersion = db.exportSnapshot(mode = SnapshotMode.Live).recurring.single().version
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        assertEquals(untouchedVersion, db.exportSnapshot(mode = SnapshotMode.Live).recurring.single().version)

        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))
        val afterSecond = db.getRecurringTransactionById(id = id).executeAsOneOrNull()
        assertEquals(LocalDate(2026, 2, 28), afterSecond?.lastMaterializedOn)
        assertTrue(db.exportSnapshot(mode = SnapshotMode.Live).recurring.single().version > untouchedVersion)
    }

    @Test
    fun generatedTransactionsCarryTheirRuleLink() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db)
        val ruleSyncId = db.exportSnapshot(mode = SnapshotMode.Live).recurring.single().syncId
        assertTrue(id > 0)
        db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31))

        val generated = db.getTransactions().executeAsList().single()
        assertEquals(ruleSyncId, generated.recurringRuleSyncId)
        assertEquals(LocalDate(2026, 1, 31), generated.recurringOccurrenceDate)
        assertEquals("$ruleSyncId-2026-01-31", db.exportSnapshot(mode = SnapshotMode.Live).transactions.single().syncId)
        assertEquals(ruleSyncId, db.exportSnapshot(mode = SnapshotMode.Live).transactions.single().recurringRuleSyncId)
    }

    @Test
    fun editingARuleLeavesPastTransactionsUntouchedAndAppliesToFuture() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db, startDate = LocalDate(2026, 1, 31))
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        val past = db.getTransactions().executeAsList().single()

        val changed = db.editRecurringTransaction(
            id = id,
            amount = 150.0,
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.RentMortgage,
            description = "Rent increase",
            frequency = RecurringFrequency.Monthly,
            startDate = LocalDate(2026, 1, 31),
            endDate = null,
            today = LocalDate(2026, 2, 28)
        )
        assertEquals(1L, changed)

        // The January occurrence was already materialized and stays as it was.
        assertEquals(100.0, db.getTransactionById(id = past.id).executeAsOneOrNull()?.amount)
        assertEquals("Rent", db.getTransactionById(id = past.id).executeAsOneOrNull()?.description)

        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))
        val february = db.getTransactions().executeAsList().single { it.dateTime == "28/02/2026" }
        assertEquals(150.0, february.amount)
        assertEquals("Rent increase", february.description)
    }

    @Test
    fun skippingOneOccurrenceKeepsTheSeriesRunning() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db)
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        val january = db.getTransactions().executeAsList().single()

        db.deleteTransaction(id = january.id)
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))

        val dates = db.getTransactions().executeAsList().map { it.dateTime }
        assertEquals(listOf("28/02/2026"), dates)
    }

    @Test
    fun undoingASkippedOccurrenceRestoresItWithoutDuplicatingIt() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db)
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        val january = db.getTransactions().executeAsList().single()

        db.deleteTransaction(id = january.id)
        assertTrue(db.getTransactions().executeAsList().isEmpty())

        assertEquals(1L, db.restoreTransaction(id = january.id))

        val restored = db.getTransactions().executeAsList().single()
        assertEquals(january.id, restored.id)
        assertEquals("31/01/2026", restored.dateTime)
        assertEquals(january.recurringRuleSyncId, restored.recurringRuleSyncId)
        assertEquals(january.recurringOccurrenceDate, restored.recurringOccurrenceDate)

        // Restoring an already live row is a no-op, and the next pass only adds February.
        assertEquals(0L, db.restoreTransaction(id = january.id))
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))
        assertEquals(
            setOf("31/01/2026", "28/02/2026"),
            db.getTransactions().executeAsList().map { it.dateTime }.toSet()
        )
    }

    @Test
    fun deletingThisAndFutureRemovesTheOccurrenceAndStopsTheRule() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db)
        assertEquals(2, db.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))
        val february = db.getTransactions().executeAsList().single { it.dateTime == "28/02/2026" }

        assertEquals(1L, db.deleteRecurringTransactionAndFuture(transactionId = february.id))

        assertTrue(db.getRecurringTransactions().executeAsList().isEmpty())
        assertEquals(listOf("31/01/2026"), db.getTransactions().executeAsList().map { it.dateTime })
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))
    }

    @Test
    fun endDateStopsGeneration() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db, endDate = LocalDate(2026, 2, 28))

        assertEquals(2, db.materializeRecurringTransactions(today = LocalDate(2026, 6, 30)))
    }

    @Test
    fun deletingAGeneratedOccurrenceDoesNotBringItBack() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db)
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        val transaction = db.getTransactions().executeAsList().single()

        db.deleteTransaction(id = transaction.id)
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        assertTrue(db.getTransactions().executeAsList().isEmpty())
    }

    @Test
    fun deletingARuleStopsFutureGeneration() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db)

        db.deleteRecurringTransaction(id = id)

        assertTrue(db.getRecurringTransactions().executeAsList().isEmpty())
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 6, 30)))
    }

    @Test
    fun rulesTravelInSnapshotsAndOnlyTheirOwnerMaterializes() = runTest {
        val owner = inMemoryDb()
        val peer = inMemoryDb()
        val ruleId = addMonthlyRule(owner)
        val shared = owner.exportSnapshot(mode = SnapshotMode.Live)

        assertEquals(1, shared.recurring.size)
        val merged = assertIs<SyncImportResult.Merged>(
            peer.importSnapshot(remote = shared, mode = SnapshotMode.Live)
        )
        assertEquals(1, merged.stats.recurringInserted)
        val received = peer.getRecurringTransactions().executeAsList().single()
        assertEquals(ruleId > 0, received.id > 0)
        assertFalse(received.isPaused)

        // The peer stores the rule but must not create rows for it.
        assertEquals(0, peer.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))
        assertTrue(peer.getTransactions().executeAsList().isEmpty())

        // The author generates as usual, and those rows sync like any other transaction.
        assertEquals(3, owner.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))
    }

    @Test
    fun liveSyncCarriesMaterializationCursorAndGeneratedTransactionLinks() = runTest {
        val owner = inMemoryDb()
        val peer = inMemoryDb()
        addMonthlyRule(owner)
        assertEquals(2, owner.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))

        val live = owner.exportSnapshot(mode = SnapshotMode.Live)
        val exportedRule = live.recurring.single()
        assertEquals("28/02/2026", exportedRule.lastMaterializedOn)
        assertEquals(2, live.transactions.size)
        assertTrue(live.transactions.all { it.recurringRuleSyncId == exportedRule.syncId })
        assertEquals(
            setOf("31/01/2026", "28/02/2026"),
            live.transactions.map { it.recurringOccurrenceDate }.toSet()
        )

        val merged = assertIs<SyncImportResult.Merged>(
            peer.importSnapshot(remote = live, mode = SnapshotMode.Live)
        )
        assertEquals(2, merged.stats.inserted)
        assertEquals(1, merged.stats.recurringInserted)

        val peerRule = peer.getRecurringTransactions().executeAsList().single()
        assertEquals(LocalDate(2026, 2, 28), peerRule.lastMaterializedOn)
        val peerTransactions = peer.getTransactions().executeAsList()
        assertEquals(2, peerTransactions.size)
        assertTrue(peerTransactions.all { it.recurringRuleSyncId == exportedRule.syncId })
        assertEquals(
            setOf(LocalDate(2026, 1, 31), LocalDate(2026, 2, 28)),
            peerTransactions.map { it.recurringOccurrenceDate }.toSet()
        )

        // The synced cursor is preserved, but only the owner is allowed to materialize the rule.
        assertEquals(0, peer.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))
    }

    @Test
    fun backupRestoreKeepsCursorLinksAndContinuesMaterializing() = runTest {
        val original = inMemoryDb()
        addMonthlyRule(original)
        assertEquals(1, original.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
        val backup = original.exportSnapshot(mode = SnapshotMode.Backup)

        val restored = inMemoryDb()
        assertIs<SyncImportResult.Merged>(
            restored.importSnapshot(remote = backup, mode = SnapshotMode.Backup)
        )

        val rule = restored.getRecurringTransactions().executeAsList().single()
        assertEquals(restored.deviceId(), rule.originId)
        assertEquals(LocalDate(2026, 1, 31), rule.lastMaterializedOn)
        val restoredTransaction = restored.getTransactions().executeAsList().single()
        assertEquals(rule.syncId, restoredTransaction.recurringRuleSyncId)
        assertEquals(LocalDate(2026, 1, 31), restoredTransaction.recurringOccurrenceDate)

        // The cursor survives the backup, so only February is generated after restoring.
        assertEquals(1, restored.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))
        assertEquals(
            setOf(LocalDate(2026, 1, 31), LocalDate(2026, 2, 28)),
            restored.getTransactions().executeAsList().map { it.recurringOccurrenceDate }.toSet()
        )
    }

    @Test
    fun pausingAndDeletingARuleAreDeltaSyncedAsAuthoredChanges() = runTest {
        val owner = inMemoryDb()
        val peer = inMemoryDb()
        val id = addMonthlyRule(owner)
        val first = owner.exportSnapshot(mode = SnapshotMode.Live)
        val cursor = first.recurring.single().version
        peer.importSnapshot(remote = first, mode = SnapshotMode.Live)

        owner.setRecurringTransactionPaused(id = id, paused = true)
        val pauseDelta = owner.exportSnapshot(mode = SnapshotMode.Live, sinceVersion = cursor)
        assertEquals(1, pauseDelta.recurring.size)
        assertTrue(pauseDelta.recurring.single().isPaused)
        peer.importSnapshot(remote = pauseDelta, mode = SnapshotMode.Live)
        assertTrue(peer.getRecurringTransactions().executeAsList().single().isPaused)

        val pauseVersion = pauseDelta.recurring.single().version
        owner.deleteRecurringTransaction(id = id)
        val deleteDelta = owner.exportSnapshot(mode = SnapshotMode.Live, sinceVersion = pauseVersion)
        val tombstone = deleteDelta.recurring.single()
        assertTrue(tombstone.isDeleted)
        val stats = assertIs<SyncImportResult.Merged>(
            peer.importSnapshot(remote = deleteDelta, mode = SnapshotMode.Live)
        )
        assertEquals(1, stats.stats.recurringUpdated)
        assertTrue(peer.getRecurringTransactions().executeAsList().isEmpty())
    }

    @Test
    fun undoingDeleteRestoresTheRuleAndFutureGeneration() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db)

        assertEquals(1L, db.deleteRecurringTransaction(id = id))
        assertTrue(db.getRecurringTransactions().executeAsList().isEmpty())

        assertEquals(1L, db.restoreRecurringTransaction(id = id))
        assertEquals(1, db.getRecurringTransactions().executeAsList().size)
        assertEquals(1, db.materializeRecurringTransactions(today = LocalDate(2026, 1, 31)))
    }

    @Test
    fun undoingThisAndFutureRestoresTheOccurrenceAndRule() = runTest {
        val db = inMemoryDb()
        addMonthlyRule(db)
        assertEquals(2, db.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))
        val february = db.getTransactions().executeAsList().single { it.dateTime == "28/02/2026" }

        assertEquals(1L, db.deleteRecurringTransactionAndFuture(transactionId = february.id))
        assertEquals(1L, db.restoreRecurringTransactionAndFuture(transactionId = february.id))

        assertEquals(1, db.getRecurringTransactions().executeAsList().size)
        assertEquals(
            setOf("31/01/2026", "28/02/2026"),
            db.getTransactions().executeAsList().map { it.dateTime }.toSet()
        )
    }

    @Test
    fun aPeerCannotEditARule() = runTest {
        val owner = inMemoryDb()
        val peer = inMemoryDb()
        addMonthlyRule(owner)
        peer.importSnapshot(
            remote = owner.exportSnapshot(mode = SnapshotMode.Live),
            mode = SnapshotMode.Live
        )
        val received = peer.getRecurringTransactions().executeAsList().single()

        val changed = peer.editRecurringTransaction(
            id = received.id,
            amount = 999.0,
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.Other,
            description = "Hacked",
            frequency = RecurringFrequency.Daily,
            startDate = LocalDate(2026, 1, 1),
            endDate = null,
            today = LocalDate(2026, 2, 1)
        )

        assertEquals(0L, changed)
        assertEquals(100.0, peer.getRecurringTransactions().executeAsList().single().amount)
    }

    @Test
    fun aPeerCannotChangeARulesPauseState() = runTest {
        val owner = inMemoryDb()
        val peer = inMemoryDb()
        val id = addMonthlyRule(owner)
        val snapshot = owner.exportSnapshot(mode = SnapshotMode.Live)
        peer.importSnapshot(remote = snapshot, mode = SnapshotMode.Live)

        // The peer's local update query refuses rows it does not own.
        val changed = peer.setRecurringTransactionPaused(id = peer.getRecurringTransactions().executeAsList().single().id, paused = true)
        assertEquals(0, changed)
        assertEquals(id > 0, peer.getRecurringTransactions().executeAsList().single().id > 0)
    }

    @Test
    fun anEchoedRuleFromAPeerIsIgnored() = runTest {
        val owner = inMemoryDb()
        val peer = inMemoryDb()
        addMonthlyRule(owner)
        val snapshot = owner.exportSnapshot(mode = SnapshotMode.Live)
        peer.importSnapshot(remote = snapshot, mode = SnapshotMode.Live)

        // Sending the owner's rule back to the owner must not alter it.
        val echo = peer.exportSnapshot(mode = SnapshotMode.Live).copy(
            deviceId = "some-other-device",
            recurring = listOf(
                SyncedRecurringTransaction(
                    syncId = snapshot.recurring.single().syncId,
                    amount = 1.0,
                    type = TransactionType.Expense,
                    category = TransactionCategory.Predefined.Other,
                    description = "hacked",
                    frequency = RecurringFrequency.Daily,
                    startDate = "01/01/2026",
                    endDate = null,
                    isPaused = false,
                    version = 99,
                    originId = "some-other-device",
                    isDeleted = false
                )
            )
        )

        val stats = assertIs<SyncImportResult.Merged>(
            owner.importSnapshot(remote = echo, mode = SnapshotMode.Live)
        )
        assertEquals(1, stats.stats.ignored)
        val rule = owner.getRecurringTransactions().executeAsList().single()
        assertEquals(100.0, rule.amount)
        assertEquals("Rent", rule.description)
    }
}
