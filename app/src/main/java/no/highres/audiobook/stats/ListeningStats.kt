package no.highres.audiobook.stats

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import no.highres.audiobook.data.ListenSession
import no.highres.audiobook.data.SessionEnd
import no.highres.audiobook.podcast.PodcastIds

/** What the You tab shows about listening. Times are real listening time in milliseconds. */
data class ListeningStats(
    /** Seven days, oldest first; the last one is today. */
    val lastSevenDays: List<Long>,
    val streakDays: Int,
    val booksFinishedThisYear: Int,
    val podcastsThisWeekMs: Long,
    /** Book or episode time that speed and skip silence saved over the last seven days. */
    val savedThisWeekMs: Long
) {
    val weekTotalMs: Long get() = lastSevenDays.sum()
    val isEmpty: Boolean get() = weekTotalMs == 0L && streakDays == 0 && booksFinishedThisYear == 0
}

/** Pure, so it is unit tested. Sessions are counted on the day they started. */
object Stats {
    /** A day counts for the streak once this much was listened to. */
    const val STREAK_MIN_MS = 60_000L

    /**
     * [notFinishedIds] are books in the library that are not finished now: a book marked "not finished" after it
     * ended no longer counts as finished this year. A book deleted since still counts.
     */
    fun compute(
        sessions: List<ListenSession>,
        nowMs: Long,
        zone: ZoneId,
        notFinishedIds: Set<String> = emptySet()
    ): ListeningStats {
        val today = day(nowMs, zone)
        val weekStart = today.minusDays(6)
        val byDay = sessions.groupBy { day(it.startedAt, zone) }.mapValues { (_, list) -> list.sumOf { it.listenedMs } }
        val week = (0L..6L).map { byDay[weekStart.plusDays(it)] ?: 0L }
        val thisWeek = sessions.filter { !day(it.startedAt, zone).isBefore(weekStart) }
        return ListeningStats(
            lastSevenDays = week,
            streakDays = streak(byDay, today),
            booksFinishedThisYear = sessions
                .filter { it.endReason == SessionEnd.FINISHED && !isEpisode(it.itemId) }
                .filter { it.itemId !in notFinishedIds }
                .filter { day(it.endedAt, zone).year == today.year }
                .map { it.itemId }
                .distinct()
                .size,
            podcastsThisWeekMs = thisWeek.filter { isEpisode(it.itemId) }.sumOf { it.listenedMs },
            savedThisWeekMs = thisWeek.sumOf { saved(it) }
        )
    }

    /** Days in a row with listening, ending today, or yesterday when nothing has been played yet today. */
    internal fun streak(byDay: Map<LocalDate, Long>, today: LocalDate): Int {
        fun listened(d: LocalDate) = (byDay[d] ?: 0L) >= STREAK_MIN_MS
        var d = if (listened(today)) today else today.minusDays(1)
        var n = 0
        while (listened(d)) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    /**
     * Item time heard minus real time spent. Never more than the top speed allows, so a seek the session missed
     * can't count as time saved.
     */
    internal fun saved(s: ListenSession): Long =
        (s.toMs - s.fromMs - s.listenedMs).coerceIn(0, s.listenedMs * (MAX_SPEED - 1))

    private const val MAX_SPEED = 3

    private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    private fun isEpisode(id: String) = id.startsWith(PodcastIds.EPISODE_PREFIX)
}
