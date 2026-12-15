package no.highres.audiobook.ui.player

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverAccentTest {
    private fun channels(argb: Int) = Triple(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)

    @Test
    fun aRedCoverWithWhiteTextGivesARedAccent() {
        val red = 0xFFEA0000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val pixels = IntArray(100) { if (it % 5 == 0) white else red }
        val light = CoverAccent.pick(pixels, dark = false)
        assertNotNull(light)
        val (r, g, b) = channels(light!!)
        assertTrue("red leads: $r $g $b", r > g * 3 && r > b * 3)
        // Readable on a light background: not too bright.
        assertTrue(r < 230)
        val (dr, dg, _) = channels(CoverAccent.pick(pixels, dark = true)!!)
        // Lighter on a dark background.
        assertTrue(dr > r && dg > g)
    }

    @Test
    fun aGreyCoverKeepsTheThemeAccent() {
        val greys = IntArray(100) {
            val v = (it * 2) and 0xFF
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        assertNull(CoverAccent.pick(greys, dark = false))
        assertNull(CoverAccent.pick(IntArray(0), dark = true))
    }

    @Test
    fun theMostPresentColourWins() {
        val blue = 0xFF1E5AD2.toInt()
        val orange = 0xFFE8821E.toInt()
        val pixels = IntArray(100) { if (it < 70) blue else orange }
        val (r, _, b) = channels(CoverAccent.pick(pixels, dark = false)!!)
        assertTrue(b > r)
    }

    @Test
    fun theWashIsAPaleTintOfTheCoversColour() {
        val navy = 0xFF14246E.toInt()
        val black = 0xFF000000.toInt()
        val pixels = IntArray(100) { if (it % 2 == 0) navy else black }
        val (r, g, b) = channels(CoverAccent.wash(pixels)!!)
        // Blue leads, and it is pale enough for dark text on top.
        assertTrue("blue leads: $r $g $b", b > r && b > g)
        assertTrue("pale: $r $g $b", r > 180 && g > 180)
        assertNull(CoverAccent.wash(IntArray(100) { black }))
    }
}
