package me.ilker.sync

import me.ilker.balance_tracker.sync.LinkedDevice
import me.ilker.sync.protocol.DeviceDescriptor
import me.ilker.sync.protocol.DeviceType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionPeerMatchTest {

    private val linked = LinkedDevice(
        deviceId = "7dfd403084e8f2240955379e168c21d3",
        alias = "Emulator A",
        fingerprint = "72F724"
    )

    private fun descriptor(deviceId: String, fingerprint: String = "72F724") = DeviceDescriptor(
        deviceId = deviceId,
        alias = "Emulator A",
        model = null,
        type = DeviceType.Mobile,
        fingerprint = fingerprint
    )

    @Test
    fun aSessionHelloWithTheFullIdMatches() {
        // Hellos carry the full id even though advertisements truncate it; both shapes must match.
        assertTrue(descriptor(linked.deviceId).isSessionPeerOf(linked))
    }

    @Test
    fun anAdvertisedPrefixAlsoMatches() {
        assertTrue(descriptor(linked.deviceId.take(8).lowercase()).isSessionPeerOf(linked))
    }

    @Test
    fun aDifferentFingerprintDoesNotMatch() {
        assertFalse(descriptor(linked.deviceId, fingerprint = "FFFFFF").isSessionPeerOf(linked))
    }

    @Test
    fun aDifferentDeviceDoesNotMatch() {
        assertFalse(
            descriptor("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b").isSessionPeerOf(linked)
        )
    }
}
