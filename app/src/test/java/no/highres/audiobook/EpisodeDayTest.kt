package no.highres.audiobook

import java.time.ZoneId
import java.time.ZonedDateTime
import no.highres.audiobook.ui.format.EpisodeDay
import no.highres.audiobook.ui.format.episodeDay
import org.junit.Assert.assertEquals
import org.junit.Test

class EpisodeDayTest {
    private val oslo = ZoneId.of("Europe/Oslo")
    private fun at(
        y: Int,
        m: Int,
        d: Int,
        h: Int = 12
    ) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, oslo).toInstant().toEpochMilli()

    @Test
    fun days() {
        val now = at(2026, 12, 12, 9)
        assertEquals(EpisodeDay.Today, episodeDay(at(2026, 12, 12, 0), now, oslo))
        assertEquals(EpisodeDay.Yesterday, episodeDay(at(2026, 12, 11, 23), now, oslo))
        assertEquals(EpisodeDay.On("Tue, Dec 8"), episodeDay(at(2026, 12, 8), now, oslo))
        assertEquals(EpisodeDay.On("Dec 30, 2025"), episodeDay(at(2025, 12, 30), now, oslo))
        assertEquals(EpisodeDay.Unknown, episodeDay(0, now, oslo))
    }
}
