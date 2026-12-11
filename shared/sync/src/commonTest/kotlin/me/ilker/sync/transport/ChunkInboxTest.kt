package me.ilker.sync.transport

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChunkInboxTest {

    /**
     * Both peers stream their snapshots at the same time, so the peer keeps delivering chunks while
     * this side is still writing its own. The old 64-slot buffer dropped everything past that limit,
     * which is why a sync worked or failed depending on how large the two ledgers were. None of these
     * chunks may be lost while the reader is busy.
     */
    @Test
    fun `every chunk survives while the reader is busy`() = runTest {
        val inbox = ChunkInbox()
        val chunks = List(2_000) { index -> byteArrayOf(index.toByte(), (index shr 8).toByte()) }

        chunks.forEach { assertTrue(inbox.deliver(it), "a chunk was dropped before the reader ran") }

        chunks.forEach { expected -> assertContentEquals(expected, inbox.receive()) }
    }

    @Test
    fun `delivering after close is reported instead of silently ignored`() = runTest {
        val inbox = ChunkInbox()
        inbox.close()

        assertFalse(inbox.deliver(byteArrayOf(1)))
    }

    @Test
    fun `reading a closed inbox fails like a dropped link`() = runTest {
        val inbox = ChunkInbox()
        inbox.close()

        assertFailsWith<SyncTransportException.Disconnected> { inbox.receive() }
    }
}
