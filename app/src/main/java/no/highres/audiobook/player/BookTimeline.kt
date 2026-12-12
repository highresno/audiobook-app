package no.highres.audiobook.player

/** Maps between a position in the whole book and a position inside one of its files. */
class BookTimeline(val fileDurationsMs: List<Long>) {
    private val starts: List<Long> = fileDurationsMs.runningFold(0L) { acc, d -> acc + d }.dropLast(1)
    val totalMs: Long = fileDurationsMs.sum()

    fun toBook(fileIndex: Int, filePositionMs: Long): Long =
        (starts.getOrElse(fileIndex) { 0L } + filePositionMs).coerceIn(0L, totalMs)

    /** Returns file index and position inside it. */
    fun toFile(bookMs: Long): Pair<Int, Long> {
        if (starts.isEmpty()) return 0 to 0L
        val ms = bookMs.coerceIn(0L, totalMs)
        val index = starts.indexOfLast { it <= ms }.coerceAtLeast(0)
        return index to (ms - starts[index])
    }
}

/** Index of the chapter that contains [positionMs], given chapter start times in order. */
fun chapterAt(chapterStartsMs: List<Long>, positionMs: Long): Int =
    chapterStartsMs.indexOfLast { it <= positionMs }.coerceAtLeast(0)
