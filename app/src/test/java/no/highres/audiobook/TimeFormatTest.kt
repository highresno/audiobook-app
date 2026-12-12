package no.highres.audiobook

import no.highres.audiobook.ui.format.clock
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.speedNumber
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {
    @Test
    fun formats() {
        assertEquals("4:05", clock(245_000))
        assertEquals("1:02:03", clock(3_723_000))
        assertEquals("4h 12m", hoursMinutes((4 * 60 + 12) * 60_000L))
        assertEquals("35m", hoursMinutes(35 * 60_000L))
        assertEquals("1", speedNumber(1f))
        assertEquals("1.25", speedNumber(1.25f))
    }
}
