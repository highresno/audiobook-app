package no.highres.audiobook.player

/** How far to step back when playback resumes after a pause, so the listener finds the thread again. */
object SmartRewind {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    fun rewindMs(pausedForMs: Long): Long = when {
        pausedForMs < MINUTE -> 0L
        pausedForMs < 5 * MINUTE -> 3_000L
        pausedForMs < HOUR -> 10_000L
        else -> 30_000L
    }

    /** Never rewinds past [floorMs], usually the start of the current chapter or 0. */
    fun resumePositionMs(positionMs: Long, pausedForMs: Long, floorMs: Long = 0L): Long =
        (positionMs - rewindMs(pausedForMs)).coerceAtLeast(floorMs.coerceAtMost(positionMs))
}
