package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndOfItemTest {
    @Test
    fun withoutSleepTimerUpNextMovesOn() {
        assertTrue(EndOfItem.advanceToNext(SleepTimerMode.Off, null))
    }

    @Test
    fun endOfChapterTimerNeverStartsTheNextItem() {
        assertFalse(EndOfItem.advanceToNext(SleepTimerMode.EndOfChapter(60_000), 0))
        assertFalse(EndOfItem.advanceToNext(SleepTimerMode.EndOfChapter(60_000), 5_000))
    }

    @Test
    fun minutesTimerCarriesOnOnlyWhileTimeIsLeft() {
        assertTrue(EndOfItem.advanceToNext(SleepTimerMode.Minutes(120_000), 120_000))
        assertFalse(EndOfItem.advanceToNext(SleepTimerMode.Minutes(0), 0))
    }

    @Test
    fun endOfEpisodeStopsWhereTheSkippedOutroStarts() {
        assertEquals(3_540_000L, EndOfItem.episodeEndMs(3_600_000, 60))
        assertEquals(3_600_000L, EndOfItem.episodeEndMs(3_600_000, 0))
        // An outro longer than half the episode is ignored, as the outro skip itself does.
        assertEquals(90_000L, EndOfItem.episodeEndMs(90_000, 60))
    }

    @Test
    fun anEmptyPlayerThatEndsAtOnceHasNotReachedTheEnd() {
        assertFalse(EndOfItem.reachedRealEnd(mediaItemCount = 0, readySinceLoad = false))
        assertFalse(EndOfItem.reachedRealEnd(mediaItemCount = 0, readySinceLoad = true))
    }

    @Test
    fun aPlayerThatNeverGotReadyHasNotReachedTheEnd() {
        assertFalse(EndOfItem.reachedRealEnd(mediaItemCount = 3, readySinceLoad = false))
    }

    @Test
    fun aPlayerThatPlayedToTheEndHasReachedIt() {
        assertTrue(EndOfItem.reachedRealEnd(mediaItemCount = 3, readySinceLoad = true))
    }
}
