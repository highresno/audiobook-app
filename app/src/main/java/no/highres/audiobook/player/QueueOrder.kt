package no.highres.audiobook.player

/** Pure rules for Up next's order, kept apart so they can be tested without a database. */
object QueueOrder {
    /** [ids] with the item at [from] moved to [to]. Out-of-range moves return the list unchanged. */
    fun move(ids: List<String>, from: Int, to: Int): List<String> {
        if (from !in ids.indices || to !in ids.indices || from == to) return ids
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    /**
     * Where a row dragged from [from] lands after moving [offsetPx] pixels, with rows [rowPx] tall: it passes a
     * neighbour once it has moved more than half a row over it.
     */
    fun dropIndex(from: Int, offsetPx: Float, rowPx: Float, count: Int): Int {
        if (rowPx <= 0f || count <= 0) return from
        val steps = (offsetPx / rowPx).let { if (it >= 0) (it + 0.5f).toInt() else (it - 0.5f).toInt() }
        return (from + steps).coerceIn(0, count - 1)
    }

    /**
     * Which queued ids Up next may start after [endedId] finished: never the item that just ended (queued while it
     * played), which would start it over at once. That one is done, so it leaves the queue.
     */
    fun afterEnd(ids: List<String>, endedId: String?): Pair<List<String>, List<String>> =
        ids.partition { it != endedId }
}
