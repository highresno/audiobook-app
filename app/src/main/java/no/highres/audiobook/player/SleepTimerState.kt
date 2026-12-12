package no.highres.audiobook.player

/** What the sleep timer is set to. Time only counts down while audio plays. */
sealed interface SleepTimerMode {
    data object Off : SleepTimerMode

    /** Playing time left before the timer stops playback. */
    data class Minutes(val remainingMs: Long) : SleepTimerMode

    /**
     * Stops when the book position reaches [endBookMs], the end of the chapter that was playing when set.
     * [SleepTimerLogic.END_NOT_KNOWN_MS] means "end of episode" on a stream whose length is not known yet.
     */
    data class EndOfChapter(val endBookMs: Long) : SleepTimerMode
}

/** Pure sleep timer logic. The engine feeds it play time and position and applies the returned volume. */
object SleepTimerLogic {
    const val FADE_MS = 10_000L
    const val SHAKE_EXTEND_MS = 10 * 60_000L

    /** Stand-in stop point for "End of episode" while a stream's length is still unknown. */
    const val END_NOT_KNOWN_MS = Long.MAX_VALUE / 4

    /** "End of episode" was chosen, but the stream has not told its length yet. */
    fun waitsForLength(mode: SleepTimerMode): Boolean =
        mode is SleepTimerMode.EndOfChapter && mode.endBookMs >= END_NOT_KNOWN_MS

    /**
     * Whether a stop during the fade-out was the listener pausing by hand (they are awake, so the timer ends).
     * A stop the engine asked for has a reason; a short audio-focus loss (a notification sound, the assistant)
     * keeps play-when-ready on. Neither cancels the timer.
     */
    fun pausedByHandWhileFading(remainingMs: Long?, engineStopped: Boolean, playWhenReady: Boolean): Boolean =
        remainingMs != null && remainingMs in 1 until FADE_MS && !engineStopped && !playWhenReady

    /** Real milliseconds left, or null when the timer is off. */
    fun remainingMs(mode: SleepTimerMode, positionMs: Long, speed: Float): Long? = when (mode) {
        SleepTimerMode.Off -> null

        is SleepTimerMode.Minutes -> mode.remainingMs.coerceAtLeast(0)

        is SleepTimerMode.EndOfChapter -> if (waitsForLength(mode)) {
            null
        } else {
            (
                (mode.endBookMs - positionMs) /
                    speed.coerceAtLeast(0.1f)
                ).toLong()
                .coerceAtLeast(0)
        }
    }

    /** Counts down [playedMs] of real playing time. */
    fun advance(mode: SleepTimerMode, playedMs: Long): SleepTimerMode = when (mode) {
        is SleepTimerMode.Minutes -> SleepTimerMode.Minutes(mode.remainingMs - playedMs.coerceAtLeast(0))
        else -> mode
    }

    /** Volume 0..1 for the fade-out over the last [FADE_MS]. */
    fun volume(remainingMs: Long?): Float = when {
        remainingMs == null -> 1f
        remainingMs >= FADE_MS -> 1f
        else -> (remainingMs.toFloat() / FADE_MS).coerceIn(0f, 1f)
    }

    fun shouldStop(remainingMs: Long?): Boolean = remainingMs != null && remainingMs <= 0

    /** Shaking adds ten minutes. End of chapter turns into minutes counted from now. */
    fun extend(mode: SleepTimerMode, positionMs: Long, speed: Float): SleepTimerMode = when (mode) {
        SleepTimerMode.Off -> mode
        else -> SleepTimerMode.Minutes((remainingMs(mode, positionMs, speed) ?: 0L) + SHAKE_EXTEND_MS)
    }
}
