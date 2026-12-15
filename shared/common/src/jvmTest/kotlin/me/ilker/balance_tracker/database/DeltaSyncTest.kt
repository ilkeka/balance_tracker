package me.ilker.balance_tracker.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.YearMonth
import me.ilker.balance_tracker.Database
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sync.LinkedDevice
import me.ilker.balance_tracker.sync.SyncSnapshot
import me.ilker.balance_tracker.sync.SyncedBudget
import me.ilker.balance_tracker.sync.SyncedTransaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Covers the part of delta sync that lives in the database: what an outgoing delta contains, and how
 * the per-peer cursor moves after an import.
 */
class DeltaSyncTest {

    private fun inMemoryDb(): DB = DB(
        JdbcSqliteDriver(
            url = JdbcSqliteDriver.IN_MEMORY,
            schema = Database.Schema.synchronous()
        )
    )

    private fun LinkedDevice.Companion.peer(id: String = "peer-id") = LinkedDevice(
        deviceId = id,
        alias = "Tablet",
        fingerprint = "ABCD1234"
    )

    private fun remoteTransaction(
        syncId: String,
        version: Long,
        originId: String = "remote",
        isDeleted: Boolean = false
    ) = SyncedTransaction(
        syncId = syncId,
        amount = 1.0,
        dateTime = "01/01/2026",
        type = TransactionType.Expense,
        category = TransactionCategory.Predefined.Other,
        description = null,
        version = version,
        originId = originId,
        isDeleted = isDeleted
    )

    private suspend fun delta(db: DB, sinceVersion: Long) =
        db.exportSnapshot(mode = SnapshotMode.Live, sinceVersion = sinceVersion)

    private suspend fun add(db: DB, amount: Double = 5.0) {
        db.addTransaction(
            amount = amount,
            dateTime = "01/01/2026",
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.Other,
            description = null
        )
    }

    @Test
    fun aFirstExportContainsTheWholeAuthoredLedger() = runTest {
        val db = inMemoryDb()
        add(db)
        add(db)

        assertEquals(2, delta(db, sinceVersion = 0).transactions.size)
    }

    @Test
    fun modificationsAndDeletionsAreIncludedAfterTheCursor() = runTest {
        val db = inMemoryDb()
        add(db, amount = 5.0)
        add(db, amount = 7.0)
        val rows = db.getTransactions().executeAsList()
        val first = rows.first { it.amount == 5.0 }.id
        val second = rows.first { it.amount == 7.0 }.id
        // The peer is assumed to have applied both rows as they were at this point.
        val cursor = db.exportSnapshot(mode = SnapshotMode.Live).transactions.maxOf { it.version }

        db.editTransaction(
            id = first,
            amount = 42.0,
            dateTime = "01/01/2026",
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.Other,
            description = null
        )
        db.deleteTransaction(second)

        val changes = delta(db, sinceVersion = cursor).transactions

        // One edit and one tombstone, each with a version newer than the cursor.
        assertEquals(2, changes.size)
        assertTrue(changes.any { it.amount == 42.0 && !it.isDeleted })
        assertTrue(changes.any { it.isDeleted })
        assertTrue(changes.all { it.version > cursor })
    }

    @Test
    fun aDeltaDoesNotEchoRowsAuthoredByThePeer() = runTest {
        val db = inMemoryDb()
        db.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer())
        add(db)

        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "remote",
                transactions = listOf(remoteTransaction(syncId = "theirs", version = 3))
            ),
            mode = SnapshotMode.Live
        )

        // The remote row is stored, but only the row this device authored can go back out.
        val exported = delta(db, sinceVersion = 0).transactions
        assertEquals(1, exported.size)
        assertEquals(db.deviceId(), exported.single().originId)
    }

    @Test
    fun importingAdvancesThePeerCursor() = runTest {
        val db = inMemoryDb()
        db.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer())

        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "remote",
                transactions = listOf(
                    remoteTransaction(syncId = "a", version = 3),
                    remoteTransaction(syncId = "b", version = 5, isDeleted = true)
                ),
                budgets = listOf(SyncedBudget(yearMonth = "2026-01", amount = 10.0, version = 4, originId = "remote"))
            ),
            mode = SnapshotMode.Live
        )

        assertEquals(5, db.appliedPeerVersion())

        // An old payload cannot move the cursor backwards.
        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "remote",
                transactions = listOf(remoteTransaction(syncId = "a", version = 3))
            ),
            mode = SnapshotMode.Live
        )
        assertEquals(5, db.appliedPeerVersion())

        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "remote",
                transactions = listOf(remoteTransaction(syncId = "c", version = 9))
            ),
            mode = SnapshotMode.Live
        )
        assertEquals(9, db.appliedPeerVersion())
    }

    @Test
    fun aNewPeerResetsTheCursorButRememberingTheSamePeerDoesNot() = runTest {
        val db = inMemoryDb()
        db.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer())
        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "remote",
                transactions = listOf(remoteTransaction(syncId = "a", version = 7))
            ),
            mode = SnapshotMode.Live
        )
        assertEquals(7, db.appliedPeerVersion())

        // The same pairing, renamed: the cursor still describes the same ledger.
        db.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer().copy(alias = "Renamed"))
        assertEquals(7, db.appliedPeerVersion())

        // A different peer cannot inherit a cursor that counted someone else's records.
        db.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer(id = "another"))
        assertEquals(0, db.appliedPeerVersion())
    }

    @Test
    fun aNewSecretResetsTheCursorEvenWithoutALinkedPeer() = runTest {
        val db = inMemoryDb()
        db.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer())
        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "remote",
                transactions = listOf(remoteTransaction(syncId = "a", version = 7))
            ),
            mode = SnapshotMode.Live
        )
        assertEquals(7, db.appliedPeerVersion())

        // Pairing out of band replaces the secret and leaves the peer unnamed until the first session.
        db.savePairing(secret = "new-secret", linkedDevice = null)
        assertEquals(0, db.appliedPeerVersion())

        // Learning that peer's id later is not a reason to wipe the cursor again.
        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "remote",
                transactions = listOf(remoteTransaction(syncId = "b", version = 4))
            ),
            mode = SnapshotMode.Live
        )
        db.savePairing(secret = "new-secret", linkedDevice = LinkedDevice.peer(id = "remote"))
        assertEquals(4, db.appliedPeerVersion())
    }

    @Test
    fun budgetsDeltasFollowTheSameCursor() = runTest {
        val db = inMemoryDb()
        // Budgets are shared settings rather than authored rows, so they need no pairing to export.
        db.setBudget(yearMonth = YearMonth(2026, 1), amount = 10.0)
        val cursor = db.exportSnapshot(mode = SnapshotMode.Live).budgets.single().version

        assertEquals(0, delta(db, sinceVersion = cursor).budgets.size)

        db.setBudget(yearMonth = YearMonth(2026, 1), amount = 20.0)
        db.setBudget(yearMonth = YearMonth(2026, 2), amount = 30.0)

        val changes = delta(db, sinceVersion = cursor).budgets
        assertEquals(2, changes.size)
        assertEquals(20.0, changes.first { it.yearMonth == "2026-01" }.amount)
        assertTrue(changes.all { it.version > cursor })
    }

    @Test
    fun aSecondSyncCarriesOnlyEditsAndTombstones() = runTest {
        val a = inMemoryDb()
        val b = inMemoryDb()
        val deviceA = a.deviceId()
        b.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer(id = deviceA))

        add(a, amount = 5.0)
        add(a, amount = 7.0)
        val rows = a.getTransactions().executeAsList()
        val edited = rows.first { it.amount == 5.0 }.id
        val deleted = rows.first { it.amount == 7.0 }.id

        // First sync: the peer has applied nothing, so it receives the whole authored ledger.
        b.importSnapshot(
            remote = a.exportSnapshot(mode = SnapshotMode.Live, sinceVersion = b.appliedPeerVersion()),
            mode = SnapshotMode.Live
        )
        assertEquals(2, b.getTransactions().executeAsList().size)
        assertTrue(b.appliedPeerVersion() > 0)

        a.editTransaction(
            id = edited,
            amount = 42.0,
            dateTime = "01/01/2026",
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.Other,
            description = null
        )
        a.deleteTransaction(deleted)

        // Second sync: the peer's cursor skips the already-applied rows but keeps both changes.
        val changes = a.exportSnapshot(
            mode = SnapshotMode.Live,
            sinceVersion = b.appliedPeerVersion()
        ).transactions
        assertEquals(2, changes.size)
        assertTrue(changes.any { it.amount == 42.0 && !it.isDeleted })
        assertTrue(changes.any { it.isDeleted })

        b.importSnapshot(
            remote = SyncSnapshot(deviceId = deviceA, transactions = changes),
            mode = SnapshotMode.Live
        )

        val visible = b.getTransactions().executeAsList()
        assertEquals(1, visible.size)
        assertEquals(42.0, visible.single().amount)
    }

    @Test
    fun aBackupImportDoesNotTouchTheCursor() = runTest {
        val db = inMemoryDb()
        db.savePairing(secret = "secret", linkedDevice = LinkedDevice.peer())

        db.importSnapshot(
            remote = SyncSnapshot(
                deviceId = "backup-device",
                transactions = listOf(remoteTransaction(syncId = "a", version = 7, originId = "backup-device"))
            ),
            mode = SnapshotMode.Backup
        )

        assertEquals(0, db.appliedPeerVersion())
    }
}
