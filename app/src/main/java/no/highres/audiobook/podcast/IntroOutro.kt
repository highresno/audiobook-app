package no.highres.audiobook.podcast

/** Skip intro and skip outro, per podcast. Pure, so it is unit tested. */
object IntroOutro {
    /** Within this much of the end an episode counts as played. */
    const val PLAYED_WITHIN_MS = 30_000L

    /**
     * Where an episode starts. Intro skip applies only when it would start from the very beginning, and never
     * past the middle of a short episode.
     */
    fun startPositionMs(savedMs: Long, introSec: Int, durationMs: Long): Long {
        if (savedMs > 0 || introSec <= 0) return savedMs.coerceAtLeast(0)
        val intro = introSec * 1000L
        return if (durationMs > 0 && intro >= durationMs / 2) 0 else intro
    }

    /** True when playback reached the part the listener wants skipped at the end (or the very end). */
    fun reachedEnd(positionMs: Long, durationMs: Long, outroSec: Int): Boolean {
        if (durationMs <= 0) return false
        val outro = outroSec * 1000L
        if (outro <= 0 || outro >= durationMs / 2) return false
        return positionMs >= durationMs - outro
    }

    /** True when a stopped episode should show as Played. */
    fun isPlayed(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= durationMs - PLAYED_WITHIN_MS
}
