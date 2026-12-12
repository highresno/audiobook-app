package no.highres.audiobook.stats

import no.highres.audiobook.data.SessionEnd
import no.highres.audiobook.data.SessionRow

/** One line in History: something that moved the listener, and where "Go back" returns to. */
data class HistoryEvent(
    val itemId: String,
    val title: String,
    val kind: Kind,
    /** Wall-clock time it happened. */
    val atMs: Long,
    /** Position in the item that Go back returns to. */
    val goBackMs: Long,
    /** Position the listener ended up at. */
    val toMs: Long
) {
    enum class Kind { JUMPED_BACK, JUMPED_AHEAD, SLEEP_TIMER }
}

/** Builds History from listening sessions. Pure, so it is unit tested. */
object History {
    /** Moves shorter than this (the skip buttons, smart rewind) are not worth a line. */
    const val MIN_JUMP_MS = 60_000L

    /**
     * Newest first. A jump is when listening to an item picks up far from where it last stopped, whether the seek
     * happened while playing or while paused. The sleep timer stopping is listed too, with Go back to where that
     * stretch of listening began, so a listener who fell asleep finds their place.
     */
    fun events(rows: List<SessionRow>, limit: Int = Int.MAX_VALUE): List<HistoryEvent> {
        val out = mutableListOf<HistoryEvent>()
        val last = mutableMapOf<String, SessionRow>()
        for (r in rows.sortedBy { it.startedAt }) {
            val prev = last[r.itemId]
            if (prev != null && prev.endReason != SessionEnd.FINISHED) {
                val moved = r.fromMs - prev.toMs
                if (kotlin.math.abs(moved) >= MIN_JUMP_MS) {
                    out += HistoryEvent(
                        itemId = r.itemId,
                        title = r.title,
                        kind = if (moved < 0) HistoryEvent.Kind.JUMPED_BACK else HistoryEvent.Kind.JUMPED_AHEAD,
                        atMs = if (prev.endReason == SessionEnd.SEEKED) prev.endedAt else r.startedAt,
                        goBackMs = prev.toMs,
                        toMs = r.fromMs
                    )
                }
            }
            if (r.endReason == SessionEnd.SLEEP_TIMER) {
                out += HistoryEvent(r.itemId, r.title, HistoryEvent.Kind.SLEEP_TIMER, r.endedAt, r.fromMs, r.toMs)
            }
            last[r.itemId] = r
        }
        return out.sortedByDescending { it.atMs }.take(limit)
    }
}
