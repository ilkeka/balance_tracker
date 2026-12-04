package me.ilker.sync

import me.ilker.sync.protocol.DeviceType
import kotlin.test.Test
import kotlin.test.assertEquals

class NearbyDeviceListTest {

    private fun device(
        address: String,
        deviceId: String = "7dfd4030",
        alias: String = "Emulator A"
    ) = NearbyDevice(
        id = address,
        deviceId = deviceId,
        alias = alias,
        model = "Pixel",
        type = DeviceType.Mobile,
        fingerprint = "72F724"
    )

    @Test
    fun theSameDeviceAtANewAddressReplacesItsRow() {
        val before = listOf(device(address = "AA:AA:AA:AA:AA:AA"))

        val after = before.withNearbyDevice(device(address = "BB:BB:BB:BB:BB:BB"))

        assertEquals(1, after.size)
        assertEquals("BB:BB:BB:BB:BB:BB", after.single().id)
    }

    @Test
    fun theReplacementKeepsTheRowsPosition() {
        val before = listOf(
            device(address = "AA:AA:AA:AA:AA:AA", deviceId = "11111111"),
            device(address = "CC:CC:CC:CC:CC:CC", deviceId = "22222222")
        )

        val after = before.withNearbyDevice(
            device(address = "DD:DD:DD:DD:DD:DD", deviceId = "11111111")
        )

        assertEquals(listOf("DD:DD:DD:DD:DD:DD", "CC:CC:CC:CC:CC:CC"), after.map { it.id })
    }

    @Test
    fun anExistingDuplicateCollapsesIntoOneRow() {
        val before = listOf(
            device(address = "AA:AA:AA:AA:AA:AA"),
            device(address = "BB:BB:BB:BB:BB:BB")
        )

        val after = before.withNearbyDevice(device(address = "CC:CC:CC:CC:CC:CC"))

        assertEquals(1, after.size)
        assertEquals("CC:CC:CC:CC:CC:CC", after.single().id)
    }

    @Test
    fun differentDevicesStaySeparateEvenWithTheSameName() {
        val before = listOf(device(address = "AA:AA:AA:AA:AA:AA", deviceId = "11111111"))

        val after = before.withNearbyDevice(
            device(address = "BB:BB:BB:BB:BB:BB", deviceId = "22222222")
        )

        assertEquals(2, after.size)
    }
}
