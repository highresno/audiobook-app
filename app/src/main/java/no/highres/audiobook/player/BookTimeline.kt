package no.highres.audiobook.player

/** Maps between a position in the whole book and a position inside one of its files. */
class BookTimeline(val fileDurationsMs: List<Long>) {
    private val starts: List<Long> = fileDurationsMs.runningFold(0L) { acc, d -> acc + d }.dropLast(1)
    val totalMs: Long = fileDurationsMs.sum()

    fun toBook(fileIndex: Int, filePositionMs: Long): Long =
        (starts.getOrElse(fileIndex) { 0L } + filePositionMs).coerceIn(0L, totalMs)

    /**
     * Returns file index and position inside it. A file of unknown (0) length stops the search there: the
     * position stays in that file until the player has measured it, instead of skipping it.
     */
    fun toFile(bookMs: Long): Pair<Int, Long> {
        if (starts.isEmpty()) return 0 to 0L
        val ms = bookMs.coerceIn(0L, totalMs)
        val index = fileDurationsMs.indices
            .firstOrNull { i -> fileDurationsMs[i] <= 0 || ms < starts[i] + fileDurationsMs[i] }
            ?: fileDurationsMs.lastIndex
        return index to (ms - starts[index]).coerceAtLeast(0L)
    }
}

/** Index of the chapter that contains [positionMs], given chapter start times in order. */
fun chapterAt(chapterStartsMs: List<Long>, positionMs: Long): Int =
    chapterStartsMs.indexOfLast { it <= positionMs }.coerceAtLeast(0)
