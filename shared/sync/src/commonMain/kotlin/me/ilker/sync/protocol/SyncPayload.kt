package me.ilker.sync.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sync.SyncSnapshot
import me.ilker.balance_tracker.sync.SyncedBudget
import me.ilker.balance_tracker.sync.SyncedRecurringTransaction

internal sealed class SyncProtocolException(message: String) : Exception(message) {
    /**
     * The payload did not carry a valid signature for the stored pairing secret, so the peer does not
     * hold it. Raised before any record reaches the database.
     */
    data object Unauthenticated : SyncProtocolException("payload failed authentication") {
        private fun readResolve(): Any = Unauthenticated
    }

    data object MalformedChunk : SyncProtocolException("chunk header is malformed") {
        private fun readResolve(): Any = MalformedChunk
    }

    data object MessageTooLarge : SyncProtocolException("message exceeded the size limit") {
        private fun readResolve(): Any = MessageTooLarge
    }

    data object MissingChunk : SyncProtocolException("a chunk of the message was never received") {
        private fun readResolve(): Any = MissingChunk
    }

    data object IncompatibleVersion : SyncProtocolException("peer speaks a different protocol version") {
        private fun readResolve(): Any = IncompatibleVersion
    }

    /** The peer presented our own descriptor, which means it found a stale advertisement of ours. */
    data object SameDevice : SyncProtocolException("the peer is this device") {
        private fun readResolve(): Any = SameDevice
    }

    /** The peer answered a sync with its unpaired descriptor, so the stored link is no longer usable. */
    data object PeerUnpaired : SyncProtocolException("the peer no longer holds the pairing secret") {
        private fun readResolve(): Any = PeerUnpaired
    }
}

/**
 * A snapshot plus the signature proving the sender holds the pairing secret.
 *
 * Authenticating the payload rather than running a challenge-response handshake means both sides
 * simply write their sealed snapshot and read the peer's, so there is no message ordering to get
 * wrong and the same bytes work over Bluetooth or as a file.
 *
 * A payload usually carries only the records the receiving device has not applied yet. The cursor
 * that decides this lives with the pairing, not in the payload, and is exchanged in the session
 * hello. Replaying an older payload is harmless rather than a vulnerability: every record carries a
 * version and the merge only accepts records that supersede the local copy, so a stale delta
 * contributes nothing. If a cursor is ever lost the next payload is simply a full one.
 */
@Serializable
internal data class SealedSyncPayload(
    val protocolVersion: Int,
    val deviceId: String,
    val signature: String,
    val transactions: List<SyncedTransactionDto>,
    val budgets: List<SyncedBudgetDto>,
    val recurring: List<SyncedRecurringTransactionDto>
)

private val TransactionListSerializer = ListSerializer(SyncedTransactionDto.serializer())
private val BudgetListSerializer = ListSerializer(SyncedBudgetDto.serializer())
private val RecurringListSerializer = ListSerializer(SyncedRecurringTransactionDto.serializer())

internal object SyncPayloadCodec {
    /** Bumped when the sealed payload gains fields, so older builds fail loudly instead of silently
     * dropping the new data. */
    const val Version: Int = 4

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    suspend fun seal(secret: ByteArray, snapshot: SyncSnapshot): String = json.encodeToString(
        SealedSyncPayload.serializer(),
        SealedSyncPayload(
            protocolVersion = Version,
            deviceId = snapshot.deviceId,
            signature = sign(
                secret = secret,
                deviceId = snapshot.deviceId,
                transactions = snapshot.transactions.map { it.toDto() },
                budgets = snapshot.budgets.map { it.toDto() },
                recurring = snapshot.recurring.map { it.toDto() }
            ),
            transactions = snapshot.transactions.map { it.toDto() },
            budgets = snapshot.budgets.map { it.toDto() },
            recurring = snapshot.recurring.map { it.toDto() }
        )
    )

    /** Verifies the signature, then returns the snapshot. Nothing is merged unless this succeeds. */
    suspend fun open(secret: ByteArray, sealed: String): SyncSnapshot {
        val payload = json.decodeFromString(SealedSyncPayload.serializer(), sealed)
        if (payload.protocolVersion != Version) throw SyncProtocolException.IncompatibleVersion

        val expected = sign(
            secret = secret,
            deviceId = payload.deviceId,
            transactions = payload.transactions,
            budgets = payload.budgets,
            recurring = payload.recurring
        )
        if (!constantTimeEquals(expected.encodeToByteArray(), payload.signature.encodeToByteArray())) {
            throw SyncProtocolException.Unauthenticated
        }

        return SyncSnapshot(
            deviceId = payload.deviceId,
            transactions = payload.transactions.map { it.toSynced() },
            budgets = payload.budgets.map { it.toSynced() },
            recurring = payload.recurring.map { it.toSynced() }
        )
    }

    /**
     * Signs the canonical serialisation of the records rather than the sealed envelope, so reordering
     * or whitespace in the envelope cannot invalidate an otherwise valid signature.
     */
    private suspend fun sign(
        secret: ByteArray,
        deviceId: String,
        transactions: List<SyncedTransactionDto>,
        budgets: List<SyncedBudgetDto>,
        recurring: List<SyncedRecurringTransactionDto>
    ): String =
        hmacSha256(
            key = secret,
            message = byteArrayOf(Version.toByte(), 0) +
                deviceId.encodeToByteArray() +
                byteArrayOf(0) +
                json.encodeToString(TransactionListSerializer, transactions).encodeToByteArray() +
                byteArrayOf(0) +
                json.encodeToString(BudgetListSerializer, budgets).encodeToByteArray() +
                byteArrayOf(0) +
                json.encodeToString(RecurringListSerializer, recurring).encodeToByteArray()
        ).toHex()
}

@Serializable
internal data class SyncedBudgetDto(
    val yearMonth: String,
    val amount: Double,
    val version: Long,
    val originId: String
)

internal fun SyncedBudget.toDto() = SyncedBudgetDto(
    yearMonth = yearMonth,
    amount = amount,
    version = version,
    originId = originId
)

internal fun SyncedBudgetDto.toSynced() = SyncedBudget(
    yearMonth = yearMonth,
    amount = amount,
    version = version,
    originId = originId
)

@Serializable
internal data class SyncedRecurringTransactionDto(
    val syncId: String,
    val amount: Double,
    val type: String,
    val category: String,
    val description: String?,
    val frequency: String,
    val startDate: String,
    val endDate: String?,
    val isPaused: Boolean,
    val version: Long,
    val originId: String,
    val isDeleted: Boolean,
    val lastMaterializedOn: String? = null
)

internal fun SyncedRecurringTransaction.toDto() = SyncedRecurringTransactionDto(
    syncId = syncId,
    amount = amount,
    type = type.name,
    category = category.value,
    description = description,
    frequency = frequency.name,
    startDate = startDate,
    endDate = endDate,
    isPaused = isPaused,
    version = version,
    originId = originId,
    isDeleted = isDeleted,
    lastMaterializedOn = lastMaterializedOn
)

internal fun SyncedRecurringTransactionDto.toSynced() = SyncedRecurringTransaction(
    syncId = syncId,
    amount = amount,
    type = runCatching { TransactionType.valueOf(type) }.getOrDefault(TransactionType.Expense),
    category = TransactionCategory.fromValue(category),
    description = description,
    frequency = runCatching { RecurringFrequency.valueOf(frequency) }.getOrDefault(RecurringFrequency.Monthly),
    startDate = startDate,
    endDate = endDate,
    isPaused = isPaused,
    version = version,
    originId = originId,
    isDeleted = isDeleted,
    lastMaterializedOn = lastMaterializedOn
)