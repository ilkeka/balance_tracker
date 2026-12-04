package me.ilker.balance_tracker.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.test.runTest
import me.ilker.balance_tracker.Database
import me.ilker.balance_tracker.sync.LinkedDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PairingTest {

    private fun inMemoryDb(): DB = DB(
        JdbcSqliteDriver(
            url = JdbcSqliteDriver.IN_MEMORY,
            schema = Database.Schema.synchronous()
        )
    )

    private fun device(alias: String = "Tablet") = LinkedDevice(
        deviceId = "peer-id",
        alias = alias,
        fingerprint = "ABCD1234"
    )

    @Test
    fun aNewPairingHasNeverSynced() = runTest {
        val db = inMemoryDb()

        db.savePairing(secret = "secret", linkedDevice = device())

        assertNull(db.lastSyncedAt())
    }

    @Test
    fun savingThePeerAgainKeepsTheLastSyncTime() = runTest {
        val db = inMemoryDb()
        db.savePairing(secret = "secret", linkedDevice = device())
        db.markSynced(at = 1_000L)

        // Remembering the peer after a session must not wipe the timestamp written just before.
        db.savePairing(secret = "secret", linkedDevice = device(alias = "Renamed"))

        assertEquals(1_000L, db.lastSyncedAt())
        assertEquals("Renamed", db.pairing()?.peerAlias)
    }

    @Test
    fun unpairingClearsTheLastSyncTime() = runTest {
        val db = inMemoryDb()
        db.savePairing(secret = "secret", linkedDevice = device())
        db.markSynced(at = 1_000L)

        db.clearPairing()
        db.savePairing(secret = "new-secret", linkedDevice = device())

        assertNull(db.lastSyncedAt())
    }
}
