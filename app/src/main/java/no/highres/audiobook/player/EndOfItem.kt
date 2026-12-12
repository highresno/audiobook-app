package no.highres.audiobook.player

/** What happens when a book or episode reaches its end. Pure, so it is unit tested. */
object EndOfItem {
    /**
     * Whether Up next may start the next item. A sleep timer set to the end of the chapter or episode means
     * "stop here", and a minutes timer that has run out means the same: the listener is asleep.
     */
    fun advanceToNext(mode: SleepTimerMode, remainingMs: Long?): Boolean = when (mode) {
        SleepTimerMode.Off -> true
        is SleepTimerMode.EndOfChapter -> false
        is SleepTimerMode.Minutes -> (remainingMs ?: 0L) > 0
    }

    /**
     * Where "End of episode" stops: where the skipped outro begins, if the podcast skips one, else the very end.
     * Uses the same rule as the outro skip itself, so the two always agree.
     */
    fun episodeEndMs(durationMs: Long, outroSec: Int): Long {
        val outro = outroSec * 1000L
        return if (outro > 0 && outro < durationMs / 2) durationMs - outro else durationMs
    }

    /**
     * Whether the player's "ended" means the item really played to its end. An empty player ends at once, and so
     * can one that never got ready; neither may mark the item finished or start Up next.
     */
    fun reachedRealEnd(mediaItemCount: Int, readySinceLoad: Boolean): Boolean = mediaItemCount > 0 && readySinceLoad
}
