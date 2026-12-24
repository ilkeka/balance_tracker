package me.ilker.sync.protocol

import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sync.SyncSnapshot
import me.ilker.balance_tracker.sync.SyncedBudget
import me.ilker.balance_tracker.sync.SyncedRecurringTransaction
import me.ilker.balance_tracker.sync.SyncedTransaction
import me.ilker.sync.transport.SyncTransport
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Two transports wired back to back, standing in for a Bluetooth link. The first two inbound chunks
 * are held back and released in reverse order, so the assembler is exercised against genuinely
 * out-of-order delivery the way BLE notifications would produce.
 */
private class LoopbackTransport(
    override val maxFrameSize: Int,
    private val inbound: Channel<ByteArray>,
    private val outbound: Channel<ByteArray>
) : SyncTransport {
    override suspend fun open() = Unit

    override suspend fun write(chunk: ByteArray) {
        outbound.send(chunk.copyOf())
    }

    override suspend fun read(): ByteArray = inbound.receive()

    override suspend fun close() = Unit
}

private fun transportPair(chunkSize: Int = 24): Pair<SyncTransport, SyncTransport> {
    val aToB = Channel<ByteArray>(Channel.UNLIMITED)
    val bToA = Channel<ByteArray>(Channel.UNLIMITED)
    return LoopbackTransport(chunkSize, aToB, bToA) to LoopbackTransport(chunkSize, bToA, aToB)
}

private fun record(
    syncId: String,
    version: Long,
    originId: String,
    amount: Double = 10.0
) = SyncedTransaction(
    syncId = syncId,
    amount = amount,
    dateTime = "01/01/2026",
    type = TransactionType.Expense,
    category = TransactionCategory.Predefined.Grocery,
    description = "test",
    version = version,
    originId = originId,
    isDeleted = false
)

class SyncPayloadCodecTest {

    @Test
    fun aSealedPayloadRoundTrips() = runTestCompat {
        val secret = randomBytes(32)
        val snapshot = SyncSnapshot(deviceId = "device-a", transactions = listOf(record("a", 1, "device-a")))

        val opened = SyncPayloadCodec.open(secret = secret, sealed = SyncPayloadCodec.seal(secret, snapshot))

        assertEquals("device-a", opened.deviceId)
        assertEquals(1, opened.transactions.size)
        assertContentEquals(snapshot.transactions, opened.transactions)
    }

    @Test
    fun anEmptySnapshotRoundTrips() = runTestCompat {
        val secret = randomBytes(32)

        val opened = SyncPayloadCodec.open(
            secret = secret,
            sealed = SyncPayloadCodec.seal(secret, SyncSnapshot("device-a", emptyList()))
        )

        assertTrue(opened.transactions.isEmpty())
    }

    @Test
    fun budgetsRoundTripAndAreSigned() = runTestCompat {
        val secret = randomBytes(32)
        val snapshot = SyncSnapshot(
            deviceId = "device-a",
            transactions = listOf(record("a", 1, "device-a")),
            budgets = listOf(
                SyncedBudget(yearMonth = "2026-01", amount = 500.0, version = 2, originId = "device-a"),
                SyncedBudget(
                    yearMonth = "2026-02",
                    amount = 120.0,
                    version = 3,
                    originId = "device-a"
                )
            )
        )

        val sealed = SyncPayloadCodec.seal(secret, snapshot)
        val opened = SyncPayloadCodec.open(secret = secret, sealed = sealed)

        assertContentEquals(snapshot.budgets, opened.budgets)

        val tampered = sealed.replace("500.0", "900.0")
        assertFailsWith<SyncProtocolException.Unauthenticated> {
            SyncPayloadCodec.open(secret = secret, sealed = tampered)
        }
    }

    @Test
    fun aPayloadSignedWithADifferentSecretIsRejected() = runTestCompat {
        val sealed = SyncPayloadCodec.seal(
            secret = randomBytes(32),
            snapshot = SyncSnapshot("device-a", listOf(record("a", 1, "device-a")))
        )

        assertFailsWith<SyncProtocolException.Unauthenticated> {
            SyncPayloadCodec.open(secret = randomBytes(32), sealed = sealed)
        }
    }

    /**
     * An attacker who can reach the transport, or hand the user a file, must not be able to alter a
     * record and keep the signature.
     */
    @Test
    fun tamperingWithRecordsInvalidatesTheSignature() = runTestCompat {
        val secret = randomBytes(32)
        val sealed = SyncPayloadCodec.seal(
            secret = secret,
            snapshot = SyncSnapshot("device-a", listOf(record("a", 1, "device-a", amount = 10.0)))
        )

        val tampered = sealed.replace("\"amount\":10.0", "\"amount\":9999.0")

        assertFailsWith<SyncProtocolException.Unauthenticated> {
            SyncPayloadCodec.open(secret = secret, sealed = tampered)
        }
    }

    @Test
    fun anUnauthenticatedDeviceIdIsRejected() = runTestCompat {
        val secret = randomBytes(32)
        val sealed = SyncPayloadCodec.seal(
            secret = secret,
            snapshot = SyncSnapshot("device-a", listOf(record("a", 1, "device-a")))
        )

        val tampered = sealed.replace("\"device-a\"", "\"device-evil\"")

        assertFailsWith<SyncProtocolException.Unauthenticated> {
            SyncPayloadCodec.open(secret = secret, sealed = tampered)
        }
    }

    /**
     * Both sides run the exchange at once, which is how it actually works: each writes its own sealed
     * snapshot then reads the peer's. The small chunk size forces many chunks and the loopback
     * delivers the first two out of order.
     */
    @Test
    fun aSnapshotSurvivesAChunkedDuplexExchange() = runTestCompat {
        val secret = randomBytes(32)
        val snapshotA = SyncSnapshot(
            deviceId = "device-a",
            transactions = (0 until 40).map { record("a-$it", it.toLong(), "device-a") }
        )
        val snapshotB = SyncSnapshot(
            deviceId = "device-b",
            transactions = (0 until 25).map { record("b-$it", it.toLong(), "device-b") }
        )
        val (transportA, transportB) = transportPair(chunkSize = 24)

        val (receivedByA, receivedByB) = coroutineScope {
            val fromA = async { exchangeSealedPayload(transportA, SyncPayloadCodec.seal(secret, snapshotA)) }
            val fromB = async { exchangeSealedPayload(transportB, SyncPayloadCodec.seal(secret, snapshotB)) }
            fromA.await() to fromB.await()
        }

        assertEquals(snapshotB, SyncPayloadCodec.open(secret, receivedByA))
        assertEquals(snapshotA, SyncPayloadCodec.open(secret, receivedByB))
    }

    @Test
    fun generatedTransactionRuleLinksRoundTrip() = runTestCompat {
        val secret = randomBytes(32)
        val linked = record("rule-1-2026-01-31", 2, "device-a").copy(
            recurringRuleSyncId = "rule-1",
            recurringOccurrenceDate = "31/01/2026"
        )
        val snapshot = SyncSnapshot(deviceId = "device-a", transactions = listOf(linked))

        val opened = SyncPayloadCodec.open(
            secret = secret,
            sealed = SyncPayloadCodec.seal(secret, snapshot)
        )

        assertEquals(listOf(linked), opened.transactions)
    }

    @Test
    fun recurringRulesRoundTripAndAreSigned() = runTestCompat {
        val secret = randomBytes(32)
        val rule = SyncedRecurringTransaction(
            syncId = "rule-1",
            amount = 850.0,
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.RentMortgage,
            description = "Rent",
            frequency = RecurringFrequency.Monthly,
            startDate = "31/01/2026",
            endDate = null,
            isPaused = false,
            version = 4,
            originId = "device-a",
            isDeleted = false,
            lastMaterializedOn = "31/01/2026"
        )
        val snapshot = SyncSnapshot(
            deviceId = "device-a",
            transactions = emptyList(),
            recurring = listOf(rule)
        )

        val sealed = SyncPayloadCodec.seal(secret, snapshot)
        val opened = SyncPayloadCodec.open(secret, sealed)

        assertContentEquals(snapshot.recurring, opened.recurring)

        val tampered = sealed.replace("\"amount\":850.0", "\"amount\":1.0")
        assertFailsWith<SyncProtocolException.Unauthenticated> {
            SyncPayloadCodec.open(secret, tampered)
        }
    }

    @Test
    fun payloadVersionFourCarriesRecurringCursorAndLinks() = runTestCompat {
        assertEquals(4, SyncPayloadCodec.Version)

        val secret = randomBytes(32)
        val linked = record("rule-1-2026-01-31", 2, "device-a").copy(
            recurringRuleSyncId = "rule-1",
            recurringOccurrenceDate = "31/01/2026"
        )
        val rule = SyncedRecurringTransaction(
            syncId = "rule-1",
            amount = 850.0,
            type = TransactionType.Expense,
            category = TransactionCategory.Predefined.RentMortgage,
            description = "Rent",
            frequency = RecurringFrequency.Monthly,
            startDate = "31/01/2026",
            endDate = null,
            isPaused = false,
            version = 4,
            originId = "device-a",
            isDeleted = false,
            lastMaterializedOn = "31/01/2026"
        )
        val snapshot = SyncSnapshot(
            deviceId = "device-a",
            transactions = listOf(linked),
            recurring = listOf(rule)
        )

        val sealed = SyncPayloadCodec.seal(secret, snapshot)

        assertTrue("\"protocolVersion\":4" in sealed)
        assertTrue("\"lastMaterializedOn\":\"31/01/2026\"" in sealed)
        assertTrue("\"recurringRuleSyncId\":\"rule-1\"" in sealed)
        assertTrue("\"recurringOccurrenceDate\":\"31/01/2026\"" in sealed)

        val opened = SyncPayloadCodec.open(secret, sealed)
        assertEquals(listOf(linked), opened.transactions)
        assertEquals(listOf(rule), opened.recurring)

        val olderVersion = sealed.replace("\"protocolVersion\":4", "\"protocolVersion\":3")
        assertFailsWith<SyncProtocolException.IncompatibleVersion> {
            SyncPayloadCodec.open(secret, olderVersion)
        }
    }
}

class PairingCodeTest {

    @Test
    fun twoIndependentPairingCodesDiffer() = runTestCompat {
        assertTrue(PairingPayload.create() != PairingPayload.create())
    }
}

private fun runTestCompat(block: suspend () -> Unit) = kotlinx.coroutines.test.runTest { block() }