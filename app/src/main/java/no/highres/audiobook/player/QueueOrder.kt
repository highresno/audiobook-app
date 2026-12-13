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
     * How far the list scrolls this frame while a row is held [topPx] below the top of a list [viewportPx] tall:
     * towards the edge the row is within one row of, faster the closer it gets, so a row can reach any place.
     */
    fun edgeScroll(topPx: Float, rowPx: Float, viewportPx: Float): Float {
        if (rowPx <= 0f || viewportPx <= rowPx * 2) return 0f
        val maxStep = rowPx / 6
        val intoTop = rowPx - topPx
        val intoBottom = topPx + rowPx * 2 - viewportPx
        return when {
            intoTop > 0f -> -maxStep * (intoTop / rowPx).coerceAtMost(1f)
            intoBottom > 0f -> maxStep * (intoBottom / rowPx).coerceAtMost(1f)
            else -> 0f
        }
    }

    /**
     * Which queued ids Up next may start after [endedId] finished: never the item that just ended (queued while it
     * played), which would start it over at once. That one is done, so it leaves the queue.
     */
    fun afterEnd(ids: List<String>, endedId: String?): Pair<List<String>, List<String>> =
        ids.partition { it != endedId }
}
