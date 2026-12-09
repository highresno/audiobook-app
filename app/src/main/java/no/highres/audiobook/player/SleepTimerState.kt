package no.highres.audiobook.player

/** What the sleep timer is set to. */
sealed interface SleepTimerMode {
    data object Off : SleepTimerMode

    /** Stops when [endsAtElapsedMs] (SystemClock.elapsedRealtime base) is reached. */
    data class Minutes(val endsAtElapsedMs: Long) : SleepTimerMode

    data object EndOfChapter : SleepTimerMode
}

/** Pure sleep timer logic. The service feeds it time and chapter info and applies the returned volume. */
object SleepTimerLogic {
    const val FADE_MS = 10_000L
    const val SHAKE_EXTEND_MS = 10 * 60_000L

    /** Milliseconds left, or null when the timer is off. */
    fun remainingMs(mode: SleepTimerMode, nowElapsedMs: Long, msToChapterEnd: Long): Long? = when (mode) {
        SleepTimerMode.Off -> null
        is SleepTimerMode.Minutes -> (mode.endsAtElapsedMs - nowElapsedMs).coerceAtLeast(0)
        SleepTimerMode.EndOfChapter -> msToChapterEnd.coerceAtLeast(0)
    }

    /** Volume 0..1 for the fade-out over the last [FADE_MS]. */
    fun volume(remainingMs: Long?): Float = when {
        remainingMs == null -> 1f
        remainingMs >= FADE_MS -> 1f
        else -> (remainingMs.toFloat() / FADE_MS).coerceIn(0f, 1f)
    }

    fun shouldStop(remainingMs: Long?): Boolean = remainingMs != null && remainingMs <= 0

    /** Shaking adds ten minutes. End of chapter turns into minutes counted from now. */
    fun extend(mode: SleepTimerMode, nowElapsedMs: Long, msToChapterEnd: Long): SleepTimerMode = when (mode) {
        SleepTimerMode.Off -> mode

        is SleepTimerMode.Minutes -> SleepTimerMode.Minutes(
            maxOf(mode.endsAtElapsedMs, nowElapsedMs) + SHAKE_EXTEND_MS
        )

        SleepTimerMode.EndOfChapter -> SleepTimerMode.Minutes(nowElapsedMs + msToChapterEnd + SHAKE_EXTEND_MS)
    }
}
