package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartRewindTest {
    @Test
    fun stepsByPauseLength() {
        assertEquals(0L, SmartRewind.rewindMs(30_000))
        assertEquals(3_000L, SmartRewind.rewindMs(2 * 60_000))
        assertEquals(10_000L, SmartRewind.rewindMs(20 * 60_000))
        assertEquals(30_000L, SmartRewind.rewindMs(3 * 3_600_000))
    }

    @Test
    fun neverGoesBeforeFloor() {
        assertEquals(5_000L, SmartRewind.resumePositionMs(8_000, 3 * 3_600_000, floorMs = 5_000))
        assertEquals(0L, SmartRewind.resumePositionMs(1_000, 3 * 3_600_000))
    }
}
