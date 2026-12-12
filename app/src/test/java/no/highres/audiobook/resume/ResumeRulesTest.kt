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
}
