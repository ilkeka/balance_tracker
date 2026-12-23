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
    fun pausedRuleDoesNotGenerateUntilResumed() = runTest {
        val db = inMemoryDb()
        val id = addMonthlyRule(db, startDate = LocalDate(2026, 1, 31))

        db.setRecurringTransactionPaused(id = id, paused = true)
        assertEquals(0, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))

        db.setRecurringTransactionPaused(id = id, paused = false)
        assertEquals(3, db.materializeRecurringTransactions(today = LocalDate(2026, 3, 31)))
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
