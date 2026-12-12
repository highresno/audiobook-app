package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SkipIconsTest {
    @Test
    fun theListenersSkipLengthsGetNumberedIcons() {
        assertEquals(SkipIcon.BACK_10, SkipIcons.back(10))
        assertEquals(SkipIcon.BACK_15, SkipIcons.back(15))
        assertEquals(SkipIcon.BACK_30, SkipIcons.back(30))
        assertEquals(SkipIcon.FORWARD_15, SkipIcons.forward(15))
        assertEquals(SkipIcon.FORWARD_30, SkipIcons.forward(30))
    }

    @Test
    fun aLengthWithoutItsOwnIconGetsAPlainArrow() {
        assertEquals(SkipIcon.FORWARD, SkipIcons.forward(60))
        assertEquals(SkipIcon.BACK, SkipIcons.back(45))
    }
}
