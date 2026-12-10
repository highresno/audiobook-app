package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerLogicTest {
    @Test
    fun fadesOverLastTenSeconds() {
        assertEquals(1f, SleepTimerLogic.volume(60_000), 0f)
        assertEquals(0.5f, SleepTimerLogic.volume(5_000), 0.001f)
        assertEquals(0f, SleepTimerLogic.volume(0), 0f)
        assertEquals(1f, SleepTimerLogic.volume(null), 0f)
    }

    @Test
    fun minutesOnlyCountPlayingTime() {
        var m: SleepTimerMode = SleepTimerMode.Minutes(15 * 60_000L)
        m = SleepTimerLogic.advance(m, 5 * 60_000L)
        assertEquals(10 * 60_000L, SleepTimerLogic.remainingMs(m, 0, 1f))
    }

    @Test
    fun endOfChapterStopsAfterBoundaryEvenWhenTickIsLate() {
        val m = SleepTimerMode.EndOfChapter(endBookMs = 100_000)
        assertFalse(SleepTimerLogic.shouldStop(SleepTimerLogic.remainingMs(m, 95_000, 1f)))
        assertTrue(SleepTimerLogic.shouldStop(SleepTimerLogic.remainingMs(m, 100_400, 1f)))
        assertEquals(2_500L, SleepTimerLogic.remainingMs(m, 95_000, 2f))
    }

    @Test
    fun shakeAddsTenMinutes() {
        assertEquals(
            SleepTimerMode.Minutes(11 * 60_000L),
            SleepTimerLogic.extend(SleepTimerMode.Minutes(60_000), positionMs = 0, speed = 1f)
        )
        assertEquals(
            SleepTimerMode.Minutes(4_000 + 10 * 60_000L),
            SleepTimerLogic.extend(SleepTimerMode.EndOfChapter(10_000), positionMs = 6_000, speed = 1f)
        )
        assertEquals(SleepTimerMode.Off, SleepTimerLogic.extend(SleepTimerMode.Off, 0, 1f))
    }
}
