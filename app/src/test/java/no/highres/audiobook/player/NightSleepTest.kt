package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NightSleepTest {
    @Test
    fun aNightAcrossMidnightCoversLateEveningAndEarlyMorning() {
        assertTrue(NightSleep.inWindow(22, 6, 22, 0))
        assertTrue(NightSleep.inWindow(22, 6, 23, 59))
        assertTrue(NightSleep.inWindow(22, 6, 0, 0))
        assertTrue(NightSleep.inWindow(22, 6, 5, 59))
        assertFalse(NightSleep.inWindow(22, 6, 6, 0))
        assertFalse(NightSleep.inWindow(22, 6, 21, 59))
        assertFalse(NightSleep.inWindow(22, 6, 12, 0))
    }

    @Test
    fun aNightStartingAtMidnightStaysInsideOneDay() {
        assertTrue(NightSleep.inWindow(0, 7, 0, 0))
        assertTrue(NightSleep.inWindow(0, 7, 6, 30))
        assertFalse(NightSleep.inWindow(0, 7, 7, 0))
        assertFalse(NightSleep.inWindow(0, 7, 23, 30))
    }

    @Test
    fun theLastChoiceIsUsedAndThirtyMinutesWhenNoneWasMade() {
        assertEquals(NightSleep.Choice.Minutes(45), NightSleep.choice(45))
        assertEquals(NightSleep.Choice.EndOfChapter, NightSleep.choice(NightSleep.END_OF_CHAPTER))
        assertEquals(NightSleep.Choice.Minutes(30), NightSleep.choice(0))
    }

    @Test
    fun itStartsOnlyWhenOnWithNoTimerOutsideTheCarAtNight() {
        assertTrue(NightSleep.shouldStart(enabled = true, timerRunning = false, carConnected = false, inWindow = true))
        assertFalse(
            NightSleep.shouldStart(enabled = false, timerRunning = false, carConnected = false, inWindow = true)
        )
        assertFalse(NightSleep.shouldStart(enabled = true, timerRunning = true, carConnected = false, inWindow = true))
        assertFalse(NightSleep.shouldStart(enabled = true, timerRunning = false, carConnected = true, inWindow = true))
        assertFalse(
            NightSleep.shouldStart(enabled = true, timerRunning = false, carConnected = false, inWindow = false)
        )
    }
}
