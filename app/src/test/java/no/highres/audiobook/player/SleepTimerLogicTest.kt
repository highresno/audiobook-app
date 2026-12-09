package no.highres.audiobook.player

import org.junit.Assert.assertEquals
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
    fun shakeAddsTenMinutes() {
        val m = SleepTimerLogic.extend(SleepTimerMode.Minutes(100_000), nowElapsedMs = 50_000, msToChapterEnd = 0)
        assertEquals(SleepTimerMode.Minutes(700_000), m)
        val c = SleepTimerLogic.extend(SleepTimerMode.EndOfChapter, nowElapsedMs = 1_000, msToChapterEnd = 4_000)
        assertEquals(SleepTimerMode.Minutes(605_000), c)
    }

    @Test
    fun stopsAtZero() {
        val r = SleepTimerLogic.remainingMs(SleepTimerMode.Minutes(10), nowElapsedMs = 20, msToChapterEnd = 0)
        assertTrue(SleepTimerLogic.shouldStop(r))
    }
}
