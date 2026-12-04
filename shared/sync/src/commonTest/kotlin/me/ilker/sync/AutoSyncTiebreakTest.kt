package me.ilker.sync

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoSyncTiebreakTest {

    @Test
    fun theSmallerIdInitiates() {
        assertTrue(shouldInitiateAutoSync(localDeviceId = "aaa", linkedDeviceId = "bbb"))
    }

    @Test
    fun theLargerIdOnlyAccepts() {
        assertFalse(shouldInitiateAutoSync(localDeviceId = "bbb", linkedDeviceId = "aaa"))
    }

    @Test
    fun theTiebreakIgnoresCase() {
        // Device ids are hex, but comparing them case-sensitively would let two devices disagree
        // about which one initiates when one side normalizes the id differently.
        assertTrue(shouldInitiateAutoSync(localDeviceId = "ABCD", linkedDeviceId = "abce"))
        assertFalse(shouldInitiateAutoSync(localDeviceId = "ABCD", linkedDeviceId = "ABCD"))
    }

    @Test
    fun aMissingIdNeverInitiates() {
        assertFalse(shouldInitiateAutoSync(localDeviceId = "", linkedDeviceId = "bbb"))
        assertFalse(shouldInitiateAutoSync(localDeviceId = "aaa", linkedDeviceId = ""))
    }
}
