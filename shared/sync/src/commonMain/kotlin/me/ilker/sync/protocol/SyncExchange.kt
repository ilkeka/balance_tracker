package me.ilker.sync.protocol

import me.ilker.sync.transport.SyncTransport

/**
 * Swaps one sealed payload with a paired device.
 *
 * Both sides write their own sealed payload and then read the peer's, so the exchange is symmetric
 * and needs no roles or handshake ordering. The caller decides the contents, which may be a full
 * ledger or a delta; because merges are per record and version ordered, repeating a sync is cheap
 * and running it twice changes nothing.
 */
internal suspend fun exchangeSealedPayload(transport: SyncTransport, sealed: String): String {
    transport.open()
    try {
        sealed.encodeToByteArray()
            .toChunks(maxFrameSize = transport.maxFrameSize)
            .forEach { transport.write(it) }

        return readMessage(transport)
    } finally {
        transport.close()
    }
}

private suspend fun readMessage(transport: SyncTransport): String {
    val assembler = MessageAssembler()
    while (true) {
        val assembled = assembler.accept(transport.read())
        if (assembled != null) return assembled.decodeToString()
    }
}