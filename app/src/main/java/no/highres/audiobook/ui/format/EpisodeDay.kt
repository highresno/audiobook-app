package no.highres.audiobook.ui.format

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How an episode's day reads in a list. */
sealed interface EpisodeDay {
    data object Today : EpisodeDay

    data object Yesterday : EpisodeDay

    /** "Tue, Dec 8" this year, "Dec 8, 2025" before. */
    data class On(val text: String) : EpisodeDay

    data object Unknown : EpisodeDay
}

fun episodeDay(ms: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.US): EpisodeDay {
    if (ms <= 0) return EpisodeDay.Unknown
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return when {
        day == today -> EpisodeDay.Today
        day == today.minusDays(1) -> EpisodeDay.Yesterday
        else -> EpisodeDay.On(shortDate(day, today, locale))
    }
}

private fun shortDate(day: LocalDate, today: LocalDate, locale: Locale): String {
    val pattern = if (day.year == today.year) "EEE, MMM d" else "MMM d, yyyy"
    return DateTimeFormatter.ofPattern(pattern, locale).format(day)
}
