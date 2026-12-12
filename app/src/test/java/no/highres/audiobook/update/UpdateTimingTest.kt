package no.highres.audiobook.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTimingTest {
    private val now = 10 * 60 * 60_000L

    private fun may(
        wants: Boolean = false,
        lastActive: Long = 0L,
        car: Boolean = false,
        work: Boolean = false
    ) = UpdateTiming.mayRestart(wants, lastActive, now, car, work)

    @Test
    fun idleForLongMayRestart() = assertTrue(may())

    @Test
    fun aRecentPauseWaits() {
        assertFalse(may(lastActive = now - 2 * 60_000L))
        assertTrue(may(lastActive = now - UpdateTiming.QUIET_AFTER_PAUSE_MS))
    }

    @Test
    fun playingCarOrWorkWaits() {
        assertFalse(may(wants = true))
        assertFalse(may(car = true))
        assertFalse(may(work = true))
    }
}
