package no.highres.audiobook.player

/** What the sleep timer is set to. Time only counts down while audio plays. */
sealed interface SleepTimerMode {
    data object Off : SleepTimerMode

    /** Playing time left before the timer stops playback. */
    data class Minutes(val remainingMs: Long) : SleepTimerMode

    /** Stops when the book position reaches [endBookMs], the end of the chapter that was playing when set. */
    data class EndOfChapter(val endBookMs: Long) : SleepTimerMode
}

/** Pure sleep timer logic. The engine feeds it play time and position and applies the returned volume. */
object SleepTimerLogic {
    const val FADE_MS = 10_000L
    const val SHAKE_EXTEND_MS = 10 * 60_000L

    /** Real milliseconds left, or null when the timer is off. */
    fun remainingMs(mode: SleepTimerMode, positionMs: Long, speed: Float): Long? = when (mode) {
        SleepTimerMode.Off -> null

        is SleepTimerMode.Minutes -> mode.remainingMs.coerceAtLeast(0)

        is SleepTimerMode.EndOfChapter -> ((mode.endBookMs - positionMs) / speed.coerceAtLeast(0.1f)).toLong()
            .coerceAtLeast(0)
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
