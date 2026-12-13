package no.highres.audiobook.resume

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeRulesTest {
    @Test
    fun resumesAChosenDeviceWhenNothingPlays() {
        assertTrue(ResumeRules.shouldResume(true, false, true, null, 1_000L))
    }

    @Test
    fun neverResumesWhenOffPlayingOrEmpty() {
        assertFalse(ResumeRules.shouldResume(false, false, true, null, 1_000L))
        assertFalse(ResumeRules.shouldResume(true, true, true, null, 1_000L))
        assertFalse(ResumeRules.shouldResume(true, false, false, null, 1_000L))
    }

    @Test
    fun quickReconnectResumesOnce() {
        val first = 10_000L
        assertFalse(ResumeRules.shouldResume(true, false, true, first, first + 30_000L))
        assertTrue(ResumeRules.shouldResume(true, false, true, first, first + ResumeRules.DEBOUNCE_MS))
    }

    @Test
    fun neverStartsAFinishedItemOver() {
        assertFalse(ResumeRules.shouldResume(true, false, true, null, 1_000L, lastItemFinished = true))
    }

    @Test
    fun waitsForTheChosenDeviceNotOtherEarbuds() {
        val car = "AA:BB:CC:DD:EE:01"
        assertFalse(ResumeRules.isChosenOutput(listOf("11:22:33:44:55:66"), car))
        assertTrue(ResumeRules.isChosenOutput(listOf("11:22:33:44:55:66", "aa:bb:cc:dd:ee:01"), car))
    }

    @Test
    fun aHiddenAddressMatchesOnItsLastParts() {
        assertTrue(ResumeRules.isChosenOutput(listOf("XX:XX:XX:XX:EE:01"), "AA:BB:CC:DD:EE:01"))
        assertFalse(ResumeRules.isChosenOutput(listOf("XX:XX:XX:XX:EE:02"), "AA:BB:CC:DD:EE:01"))
    }

    @Test
    fun withoutAddressesAnyBluetoothOutputCounts() {
        assertTrue(ResumeRules.isChosenOutput(listOf(""), "AA:BB:CC:DD:EE:01"))
        assertFalse(ResumeRules.isChosenOutput(emptyList(), "AA:BB:CC:DD:EE:01"))
    }
}
