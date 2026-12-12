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

    class Relearned(val durations: List<Long>, val chapters: List<Chapter>)

    /**
     * File [fileIndex] really lasts [realMs]. Returns the corrected file lengths and chapters, or null when the
     * stored length is already right. Chapters in later files move by the difference; the last chapter of this
     * file ends where the file now ends, and no chapter of this file reaches past it.
     */
    fun relearn(durations: List<Long>, fileIndex: Int, realMs: Long, chapters: List<Chapter>): Relearned? {
        val old = durations.getOrNull(fileIndex) ?: return null
        if (realMs <= 0 || abs(realMs - old) < TOLERANCE_MS) return null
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
        return Relearned(durations.toMutableList().also { it[fileIndex] = realMs }, moved)
    }

    /**
     * Whether a saved book position can be placed yet: every file before it has a known length. With unknown
     * (0) lengths the position would land in the wrong file, so it waits until the player has measured them.
     */
    fun canPlace(durations: List<Long>, positionMs: Long): Boolean {
        if (positionMs <= 0) return true
        var start = 0L
        for (d in durations) {
            if (d <= 0) return false
            if (positionMs < start + d) return true
            start += d
        }
        return true
    }
}
