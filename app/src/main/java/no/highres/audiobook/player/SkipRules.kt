package no.highres.audiobook.player

/** Where a skip button lands. */
object SkipRules {
    /** A skip forward stops this far before the end, so one tap near the end never finishes the item. */
    const val END_MARGIN_MS = 1_000L

    /** [totalMs] is 0 when the length isn't known yet; the skip then goes the whole way. */
    fun forwardTarget(positionMs: Long, skipMs: Long, totalMs: Long): Long {
        val wanted = positionMs + skipMs
        if (totalMs <= 0) return wanted
        val limit = (totalMs - END_MARGIN_MS).coerceAtLeast(0L)
        return if (wanted <= limit) wanted else maxOf(positionMs, limit)
    }
}
