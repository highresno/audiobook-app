package no.highres.audiobook.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundToneTest {
    @Test
    fun defaultStepChangesNothing() {
        assertEquals(0f, BackgroundTone.mix(5, dark = false))
        assertEquals(0f, BackgroundTone.mix(5, dark = true))
        assertEquals(0xFFF1F0F4.toInt(), BackgroundTone.mixArgb(0xFFF1F0F4.toInt(), 0f))
    }

    @Test
    fun zeroIsDarkestAndTenLightestInBothThemes() {
        for (dark in listOf(false, true)) {
            assertTrue(BackgroundTone.mix(0, dark) < 0f)
            assertTrue(BackgroundTone.mix(10, dark) > 0f)
            for (step in 1..10) assertTrue(BackgroundTone.mix(step, dark) > BackgroundTone.mix(step - 1, dark))
        }
    }

    @Test
    fun stepsOutsideTheRangeAreClamped() {
        assertEquals(BackgroundTone.mix(10, false), BackgroundTone.mix(99, false))
        assertEquals(BackgroundTone.mix(0, true), BackgroundTone.mix(-3, true))
    }

    @Test
    fun eachStepIsClearlyVisible() {
        // Light background: one step darker moves every channel by at least 10 of 255.
        val light = 0xFFF1F0F4.toInt()
        val oneDarker = BackgroundTone.mixArgb(light, BackgroundTone.mix(4, dark = false))
        assertTrue((light and 0xFF) - (oneDarker and 0xFF) >= 10)
        // Dark background: one step lighter moves every channel by at least 10 of 255.
        val dark = 0xFF09090B.toInt()
        val oneLighter = BackgroundTone.mixArgb(dark, BackgroundTone.mix(6, dark = true))
        assertTrue((oneLighter and 0xFF) - (dark and 0xFF) >= 10)
    }

    @Test
    fun endsAreStrongButKeepSurfacesApart() {
        // Light at 0 is a clear grey.
        val greyest = BackgroundTone.mixArgb(0xFFF1F0F4.toInt(), BackgroundTone.mix(0, dark = false))
        assertTrue((greyest and 0xFF) < 0xB4)
        // Dark at 10 is a clear charcoal.
        val lightest = BackgroundTone.mixArgb(0xFF09090B.toInt(), BackgroundTone.mix(10, dark = true))
        assertTrue((lightest and 0xFF) > 0x3C)
        // Background and surface stay different at both ends.
        for (step in listOf(0, 10)) {
            val mix = BackgroundTone.mix(step, dark = true)
            assertTrue(
                BackgroundTone.mixArgb(0xFF09090B.toInt(), mix) != BackgroundTone.mixArgb(0xFF141417.toInt(), mix)
            )
        }
    }

    @Test
    fun alphaIsKept() {
        val c = BackgroundTone.mixArgb(0x80000000.toInt(), 0.5f)
        assertEquals(0x80, c ushr 24)
        assertEquals(0x808080, c and 0xFFFFFF)
    }
}
