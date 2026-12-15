package me.ilker.sync.protocol

/**
 * Reassembles a message that was split into transport-sized chunks.
 *
 * BLE characteristics move far less data than a snapshot needs (an MTU is typically 20 to 500
 * bytes), so every message is chunked. Chunks may arrive out of order or be duplicated by a retrying
 * stack, hence the sequence numbers and the [total] count. Only one message is ever in flight on a
 * link, so a chunk whose [total] disagrees with the message being assembled is a corrupt stream
 * rather than the start of a new message.
 *
 * Header layout, big-endian: `[sequence: 2][total: 2][payload...]`.
 */
internal class MessageAssembler(
    private val maxMessageSize: Int = DefaultMaxMessageSize
) {
    private var chunks: MutableMap<Int, ByteArray>? = null
    private var expectedTotal: Int = 0
    private var receivedBytes: Int = 0

    /**
     * Feeds one chunk and returns a message once the final chunk of a sequence arrives, otherwise
     * null. A message that would exceed [maxMessageSize] is rejected rather than buffered.
     *
     * Completion is driven by having every sequence number from zero to [expectedTotal] - 1, not by
     * counting distinct chunks. Counting alone would assemble a message that is missing one chunk
     * while an out-of-range or duplicate sequence made the count match, which surfaced as corrupt
     * snapshots that could never authenticate.
     *
     * [onProgress] receives the number of distinct chunks held so far and the total the message was
     * framed into. It is called after every accepted chunk, including the last one, so a caller can
     * turn the chunk count into a percentage without peeking inside the assembler.
     */
    fun accept(
        chunk: ByteArray,
        onProgress: ((received: Int, total: Int) -> Unit)? = null
    ): ByteArray? {
        if (chunk.size < HeaderSize) throw SyncProtocolException.MalformedChunk

        val sequence = ((chunk[0].toInt() and 0xFF) shl 8) or (chunk[1].toInt() and 0xFF)
        val total = ((chunk[2].toInt() and 0xFF) shl 8) or (chunk[3].toInt() and 0xFF)
        if (total == 0) throw SyncProtocolException.MalformedChunk
        // A sequence outside the advertised total can never be part of this message. Accepting it
        // would let the map grow past `total` and assemble a truncated body.
        if (sequence >= total) throw SyncProtocolException.MalformedChunk

        val payload = chunk.copyOfRange(HeaderSize, chunk.size)

        val pending = chunks ?: mutableMapOf<Int, ByteArray>().also { started ->
            chunks = started
            expectedTotal = total
        }

        // The transport carries one message at a time, so a different total means the stream is
        // corrupt. Failing loudly is better than assembling two messages into one.
        if (total != expectedTotal) {
            reset()
            throw SyncProtocolException.MalformedChunk
        }

        val previous = pending[sequence]
        val added = payload.size - (previous?.size ?: 0)
        if (receivedBytes + added > maxMessageSize) {
            reset()
            throw SyncProtocolException.MessageTooLarge
        }

        // A retransmitted chunk replaces the earlier copy, so duplicates are idempotent instead of
        // making the count exceed the total.
        pending[sequence] = payload
        receivedBytes += added
        onProgress?.invoke(pending.size, expectedTotal)

        if (pending.size < expectedTotal) return null

        val assembled = ByteArray(receivedBytes)
        var offset = 0
        for (index in 0 until expectedTotal) {
            val part = pending[index] ?: run {
                reset()
                throw SyncProtocolException.MissingChunk
            }
            part.copyInto(assembled, destinationOffset = offset)
            offset += part.size
        }
        reset()
        return assembled
    }

    fun reset() {
        chunks = null
        expectedTotal = 0
        receivedBytes = 0
    }

    companion object {
        const val HeaderSize: Int = 4
        const val DefaultMaxMessageSize: Int = 8 * 1024 * 1024
    }
}

/**
 * Splits a message into frames no larger than [maxFrameSize], header included.
 *
 * The budget covers the whole frame rather than just the payload: a Bluetooth link can only carry
 * `MTU - 3` bytes in one notification or write, and the four header bytes are part of that. Treating
 * the budget as payload-only would make every frame four bytes too large, which the peer rejects or
 * silently truncates, so the exchange would never finish.
 */
internal fun ByteArray.toChunks(maxFrameSize: Int): List<ByteArray> {
    val payloadSize = maxFrameSize - MessageAssembler.HeaderSize
    require(payloadSize > 0) { "frame size too small for header" }
    if (isEmpty()) return listOf(frame(sequence = 0, total = 1, payload = ByteArray(0)))

    val total = (size + payloadSize - 1) / payloadSize
    return (0 until total).map { index ->
        val start = index * payloadSize
        val end = minOf(start + payloadSize, size)
        frame(sequence = index, total = total, payload = copyOfRange(start, end))
    }
}

private fun frame(sequence: Int, total: Int, payload: ByteArray): ByteArray = ByteArray(
    MessageAssembler.HeaderSize + payload.size
).also { frame ->
    frame[0] = (sequence shr 8 and 0xFF).toByte()
    frame[1] = (sequence and 0xFF).toByte()
    frame[2] = (total shr 8 and 0xFF).toByte()
    frame[3] = (total and 0xFF).toByte()
    payload.copyInto(frame, destinationOffset = MessageAssembler.HeaderSize)
}
