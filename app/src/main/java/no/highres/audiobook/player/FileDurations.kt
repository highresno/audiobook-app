package no.highres.audiobook.player

import kotlin.math.abs
import no.highres.audiobook.data.Chapter

/**
 * File lengths read at import can be wrong (VBR MP3s without a header) or 0. Once the player knows a file's real
 * length, the book's timeline and chapters are corrected with it, so positions and chapters stop drifting.
 */
object FileDurations {
    /** Differences smaller than this are left alone, so rounding never rewrites the database. */
    const val TOLERANCE_MS = 1_000L

    /**
     * A measurement less than half or more than twice a known length is not believed. Wrong import lengths are
     * off by a fraction (a VBR estimate); a factor of two means a damaged, cut-off or half-copied file, and
     * learning from it would cut chapters off and move bookmarks for good, then carry that to Drive.
     */
    const val MAX_FACTOR = 2

    /** Whether [realMs] is a believable correction of the stored [storedMs] (0: unknown, anything goes). */
    fun believable(storedMs: Long, realMs: Long): Boolean =
        realMs > 0 && (storedMs <= 0 || (realMs * MAX_FACTOR >= storedMs && realMs <= storedMs * MAX_FACTOR))

    class Relearned(val durations: List<Long>, val chapters: List<Chapter>)

    /**
     * File [fileIndex] really lasts [realMs]. Returns the corrected file lengths and chapters, or null when the
     * stored length is already right. Chapters in later files move by the difference; the last chapter of this
     * file ends where the file now ends, and no chapter of this file reaches past it. A chapter that started past
     * the file's new end would be left with no length at all: it is dropped (the file keeps at least one), and the
     * chapters are numbered again from 0. A measurement that isn't [believable] is ignored.
     */
    fun relearn(durations: List<Long>, fileIndex: Int, realMs: Long, chapters: List<Chapter>): Relearned? {
        val old = durations.getOrNull(fileIndex) ?: return null
        if (!believable(old, realMs) || abs(realMs - old) < TOLERANCE_MS) return null
        val delta = realMs - old
        val fileStart = durations.take(fileIndex).sum()
        val fileEnd = fileStart + realMs
        val lastInFile = chapters.lastOrNull { it.fileIndex == fileIndex }?.index
        val moved = chapters.map { c ->
            when {
                c.fileIndex > fileIndex -> c.copy(startMs = c.startMs + delta, endMs = c.endMs + delta)

                c.fileIndex == fileIndex -> {
                    val start = c.startMs.coerceIn(fileStart, fileEnd)
                    val end = if (c.index == lastInFile) fileEnd else c.endMs.coerceIn(start, fileEnd)
                    c.copy(startMs = start, endMs = end)
                }

                else -> c
            }
        }
        val firstInFile = moved.firstOrNull { it.fileIndex == fileIndex }?.index
        val kept = moved.filter { c -> c.fileIndex != fileIndex || c.endMs > c.startMs || c.index == firstInFile }
            .mapIndexed { i, c -> if (c.index == i) c else c.copy(index = i) }
        return Relearned(durations.toMutableList().also { it[fileIndex] = realMs }, kept)
    }

    /**
     * Whether a saved book position can be placed yet: every file before it has a known length. With unknown
     * (0) lengths the position would land in the wrong file, so it waits until the player has measured them.
     */
    fun canPlace(durations: List<Long>, positionMs: Long): Boolean {
        if (positionMs <= 0) return true
        var start = 0L
        for (d in durations) {
            // The very start of a file of unknown length is a known place; anything past it is not.
            if (d <= 0) return positionMs == start
            if (positionMs < start + d) return true
            start += d
        }
        return true
    }

    /** Index of the first file of unknown (0) length, or 0 when every length is known. */
    fun firstUnknown(durations: List<Long>): Int = durations.indexOfFirst { it <= 0 }.coerceAtLeast(0)

    /**
     * Moves a position from the old file lengths to the corrected ones, so it keeps pointing at the same spot in
     * the same file (a bookmark, a History entry). A spot past a file's new end goes to that end.
     */
    fun remap(oldDurations: List<Long>, newDurations: List<Long>, positionMs: Long): Long {
        if (oldDurations.size != newDurations.size || oldDurations == newDurations) return positionMs
        val (index, offset) = BookTimeline(oldDurations).toFile(positionMs)
        val newLength = newDurations[index]
        val inFile = if (newLength > 0) offset.coerceAtMost(newLength) else offset
        return newDurations.take(index).sum() + inFile
    }
}
