package no.highres.audiobook

import no.highres.audiobook.ui.format.clock
import no.highres.audiobook.ui.format.hoursAndMinutes
import no.highres.audiobook.ui.format.speedNumber
import no.highres.audiobook.ui.format.timeLeftMs
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {
    @Test
    fun formats() {
        assertEquals("4:05", clock(245_000))
        assertEquals("1:02:03", clock(3_723_000))
        assertEquals(4L to 12L, hoursAndMinutes((4 * 60 + 12) * 60_000L))
        assertEquals(0L to 35L, hoursAndMinutes(35 * 60_000L))
        assertEquals(0L to 0L, hoursAndMinutes(-5))
        assertEquals("1", speedNumber(1f))
        assertEquals("1.25", speedNumber(1.25f))
    }

    @Test
    fun timeLeftFollowsTheSpeed() {
        assertEquals(40 * 60_000L, timeLeftMs(60 * 60_000L, 1.5f))
        assertEquals(60 * 60_000L, timeLeftMs(60 * 60_000L, 1f))
        assertEquals(0L, timeLeftMs(-5_000L, 1f))
    }
}
