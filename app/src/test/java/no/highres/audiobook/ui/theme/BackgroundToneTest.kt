package no.highres.audiobook.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundToneTest {
    @Test
    fun defaultStepChangesNothing() {
        assertEquals(0, BackgroundTone.shift(5, dark = false))
        assertEquals(0, BackgroundTone.shift(5, dark = true))
        assertEquals(0xFFF1F0F4.toInt(), BackgroundTone.shiftArgb(0xFFF1F0F4.toInt(), 0))
    }

    @Test
    fun zeroIsDarkestAndTenLightestInBothThemes() {
        for (dark in listOf(false, true)) {
            assertTrue(BackgroundTone.shift(0, dark) < 0)
            assertTrue(BackgroundTone.shift(10, dark) > 0)
            assertTrue(BackgroundTone.shift(4, dark) > BackgroundTone.shift(3, dark))
        }
    }

    @Test
    fun stepsOutsideTheRangeAreClamped() {
        assertEquals(BackgroundTone.shift(10, false), BackgroundTone.shift(99, false))
        assertEquals(BackgroundTone.shift(0, true), BackgroundTone.shift(-3, true))
    }

    @Test
    fun endsStayOffPureBlackAndWhite() {
        // Dark background at its darkest: not pure black.
        val darkest = BackgroundTone.shiftArgb(0xFF09090B.toInt(), BackgroundTone.shift(0, dark = true))
        assertEquals(0xFF040404.toInt(), darkest)
        // Light background at its lightest: not pure white.
        val lightest = BackgroundTone.shiftArgb(0xFFF1F0F4.toInt(), BackgroundTone.shift(10, dark = false))
        assertEquals(0xFFFBFBFB.toInt(), lightest)
    }

    @Test
    fun pureWhiteSurfacesStayWhiteWhenLightened() {
        assertEquals(0xFFFFFFFF.toInt(), BackgroundTone.shiftArgb(0xFFFFFFFF.toInt(), 20))
    }

    @Test
    fun stepsAreSmall() {
        // Light background at its darkest stays a pale grey.
        val darkened = BackgroundTone.shiftArgb(0xFFF1F0F4.toInt(), BackgroundTone.shift(0, dark = false))
        assertEquals(0xFFDDDCE0.toInt(), darkened)
    }

    @Test
    fun alphaIsKept() {
        val c = BackgroundTone.shiftArgb(0x80102030.toInt(), 10)
        assertEquals(0x80, c ushr 24)
        assertEquals(0x1A2A3A, c and 0xFFFFFF)
    }
}
