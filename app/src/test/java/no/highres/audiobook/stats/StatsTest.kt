package no.highres.audiobook.stats

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import no.highres.audiobook.data.ListenSession
import no.highres.audiobook.data.SessionEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val day = 24 * 60 * 60 * 1000L
    private val min = 60_000L

    /** Noon on 2026-12-12 (a Saturday), UTC. */
    private val now = LocalDate.of(2026, 12, 12).atStartOfDay(zone).toInstant().toEpochMilli() + day / 2

    private fun session(
        daysAgo: Int,
        minutes: Long,
        item: String = "book",
        content: Long = minutes * min,
        end: SessionEnd = SessionEnd.PAUSED
    ): ListenSession {
        val start = now - daysAgo * day
        return ListenSession(
            itemId = item,
            startedAt = start,
            endedAt = start + minutes * min,
            fromMs = 0,
            toMs = content,
            endReason = end
        )
    }

    @Test
    fun weekHasSevenDaysEndingToday() {
        val stats = Stats.compute(listOf(session(0, 30), session(6, 10), session(7, 99)), now, zone)
        assertEquals(listOf(10 * min, 0, 0, 0, 0, 0, 30 * min), stats.lastSevenDays)
        assertEquals(40 * min, stats.weekTotalMs)
    }

    @Test
    fun streakCountsDaysInARowAndForgivesAnEmptyToday() {
        val stats = Stats.compute(listOf(session(1, 5), session(2, 5), session(3, 5), session(5, 5)), now, zone)
        assertEquals(3, stats.streakDays)
        // Less than a minute does not keep a streak alive.
        val short = Stats.compute(listOf(session(0, 0), session(1, 5)), now, zone)
        assertEquals(1, short.streakDays)
    }

    @Test
    fun podcastsAndBooksFinishedAreCountedApart() {
        val stats = Stats.compute(
            listOf(
                session(0, 20, item = "ep_abc"),
                session(1, 10, item = "b1", end = SessionEnd.FINISHED),
                session(2, 10, item = "b1", end = SessionEnd.FINISHED),
                session(3, 10, item = "ep_x", end = SessionEnd.FINISHED)
            ),
            now,
            zone
        )
        assertEquals(30 * min, stats.podcastsThisWeekMs)
        assertEquals(1, stats.booksFinishedThisYear)
    }

    @Test
    fun aBookMarkedNotFinishedLaterNoLongerCountsAsFinished() {
        val sessions = listOf(
            session(1, 10, item = "b1", end = SessionEnd.FINISHED),
            session(2, 10, item = "b2", end = SessionEnd.FINISHED)
        )
        assertEquals(1, Stats.compute(sessions, now, zone, notFinishedIds = setOf("b1")).booksFinishedThisYear)
        // A book no longer in the library (deleted) still counts.
        assertEquals(2, Stats.compute(sessions, now, zone, notFinishedIds = setOf("b3")).booksFinishedThisYear)
    }

    @Test
    fun timeSavedIsWhatSpeedSkippedButNeverMoreThanTopSpeedAllows() {
        // 30 minutes of book in 20 minutes of listening at 1.5x.
        assertEquals(10 * min, Stats.compute(listOf(session(0, 20, content = 30 * min)), now, zone).savedThisWeekMs)
        // A seek the session missed would look like hours saved: capped at 3x.
        assertEquals(20 * min, Stats.compute(listOf(session(0, 10, content = 600 * min)), now, zone).savedThisWeekMs)
    }

    @Test
    fun nothingPlayedIsEmpty() {
        assertTrue(Stats.compute(emptyList(), now, zone).isEmpty)
    }
}
