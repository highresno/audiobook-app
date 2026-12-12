package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroOutroTest {
    @Test
    fun introOnlyFromTheStart() {
        assertEquals(30_000L, IntroOutro.startPositionMs(0, 30, 3_600_000))
        assertEquals(12_000L, IntroOutro.startPositionMs(12_000, 30, 3_600_000))
        assertEquals(0L, IntroOutro.startPositionMs(0, 0, 3_600_000))
        // Unknown length: still skip.
        assertEquals(15_000L, IntroOutro.startPositionMs(0, 15, 0))
        // Never skip half of a short episode.
        assertEquals(0L, IntroOutro.startPositionMs(0, 60, 100_000))
    }

    @Test
    fun outro() {
        assertFalse(IntroOutro.reachedEnd(3_500_000, 3_600_000, 0))
        assertFalse(IntroOutro.reachedEnd(3_500_000, 3_600_000, 60))
        assertTrue(IntroOutro.reachedEnd(3_540_000, 3_600_000, 60))
        assertFalse(IntroOutro.reachedEnd(3_540_000, 0, 60))
        assertFalse(IntroOutro.reachedEnd(90_000, 100_000, 60))
    }

    @Test
    fun played() {
        assertTrue(IntroOutro.isPlayed(3_580_000, 3_600_000))
        assertFalse(IntroOutro.isPlayed(3_000_000, 3_600_000))
        assertFalse(IntroOutro.isPlayed(10, 0))
    }
}
