package me.ilker.sync.transport

import kotlinx.coroutines.channels.Channel

/**
 * Buffers the chunks a platform callback receives until the session reader consumes them.
 *
 * The protocol streams both snapshots at the same time, so a transport keeps receiving the peer's
 * chunks while the session is still busy writing its own snapshot to the peer. That used to be a
 * bounded queue: once it filled, the callback dropped chunks with no error, and the transfer stalled
 * waiting for data that had already been thrown away. That is why a sync succeeded or failed
 * depending on how large the two ledgers happened to be.
 *
 * The queue is therefore unbounded. A single message is capped by the framing layer, and the reader
 * drains the queue as soon as its own write finishes, so memory stays bounded by the snapshot size.
 */
internal class ChunkInbox {
    private val chunks = Channel<ByteArray>(Channel.UNLIMITED)

    /** Queues a chunk. Returns false only once the session has been closed. */
    fun deliver(chunk: ByteArray): Boolean = chunks.trySend(chunk).isSuccess

    /** Waits for the next chunk, failing like a real transport when the session is closed. */
    suspend fun receive(): ByteArray = chunks.receiveCatching().getOrNull()
        ?: throw SyncTransportException.Disconnected("the peer disconnected")

    fun close() {
        chunks.close()
    }
}
