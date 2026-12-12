package no.highres.audiobook.importer

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Splits one long audio file without chapter marks into chapters at its long silences, the pauses narrators leave
 * between chapters. Pure: the importer decodes the audio and feeds the samples to a [LevelMeter]; this decides
 * where chapters start. When the file has no usable silences, it is cut into even parts instead.
 */
object SilenceChapters {
    /** Only files at least this long are split: a shorter file is one chapter. */
    const val MIN_FILE_MS = 40 * 60_000L

    /** A pause must last this long to count as a chapter break. Pauses between sentences are much shorter. */
    const val MIN_SILENCE_MS = 2_000L

    /** No chapter is shorter than this, so a book never ends up with hundreds of tiny chapters. */
    const val MIN_CHAPTER_MS = 5 * 60_000L

    /** Length of the even parts used when no silences are found. */
    const val FALLBACK_PART_MS = 30 * 60_000L

    /** A chapter starts this long before the voice comes back, so its first word is never cut. */
    const val LEAD_IN_MS = 300L

    /** The loudness of the quietest few percent of the file, plus this, is what counts as silence. */
    private const val ABOVE_FLOOR_DB = 8f
    private const val MIN_THRESHOLD_DB = -60f
    private const val MAX_THRESHOLD_DB = -35f
    private const val FLOOR_PERCENTILE = 0.05

    /** A pause that is "silent", from [startMs] to [endMs] in the file. */
    data class Silence(val startMs: Long, val endMs: Long) {
        val lengthMs: Long get() = endMs - startMs
    }

    /**
     * Chapter start times (after the first chapter, which starts at 0) for a file lasting [durationMs], from its
     * loudness in dBFS per window of [windowMs]. Empty when the file is too short or has no long silences.
     */
    fun breaks(levelsDb: FloatArray, windowMs: Long, durationMs: Long): List<Long> {
        if (durationMs < MIN_FILE_MS || levelsDb.isEmpty()) return emptyList()
        val silences = silences(levelsDb, windowMs, threshold(levelsDb))
        return pick(silences, durationMs)
    }

    /** The loudness below which a window counts as silent, from the file's own quietest parts. */
    fun threshold(levelsDb: FloatArray): Float {
        val sorted = levelsDb.sortedArray()
        val floor = sorted[((sorted.size - 1) * FLOOR_PERCENTILE).toInt()]
        return (floor + ABOVE_FLOOR_DB).coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB)
    }

    /** Runs of silent windows lasting at least [MIN_SILENCE_MS]. */
    fun silences(levelsDb: FloatArray, windowMs: Long, thresholdDb: Float): List<Silence> {
        val out = mutableListOf<Silence>()
        var runStart = -1
        for (i in 0..levelsDb.size) {
            val silent = i < levelsDb.size && levelsDb[i] < thresholdDb
            if (silent && runStart < 0) runStart = i
            if (!silent && runStart >= 0) {
                val s = Silence(runStart * windowMs, i * windowMs)
                if (s.lengthMs >= MIN_SILENCE_MS) out += s
                runStart = -1
            }
        }
        return out
    }

    /**
     * Chooses chapter starts among [silences]: the longest pauses first, each at least [MIN_CHAPTER_MS] from the
     * file's start and end and from every break already chosen. A chapter starts just before the voice returns.
     */
    fun pick(silences: List<Silence>, durationMs: Long): List<Long> {
        val chosen = mutableListOf<Long>()
        for (s in silences.sortedByDescending { it.lengthMs }) {
            val start = max(s.startMs, s.endMs - LEAD_IN_MS)
            if (start < MIN_CHAPTER_MS || durationMs - start < MIN_CHAPTER_MS) continue
            if (chosen.any { abs(it - start) < MIN_CHAPTER_MS }) continue
            chosen += start
        }
        return chosen.sorted()
    }

    /** Even parts of [FALLBACK_PART_MS] for a long file with no usable silences; empty for a short one. */
    fun evenBreaks(durationMs: Long): List<Long> {
        if (durationMs < MIN_FILE_MS) return emptyList()
        val parts = ((durationMs + FALLBACK_PART_MS / 2) / FALLBACK_PART_MS).coerceAtLeast(1)
        val step = durationMs / parts
        return (1 until parts).map { it * step }
    }

    /** Chapter marks for the file: "Chapter 1" at the start, then one at each break. */
    fun marks(breaks: List<Long>, chapterName: (Int) -> String = ::defaultChapterName): List<FileChapterMark> {
        if (breaks.isEmpty()) return emptyList()
        return (listOf(0L) + breaks).mapIndexed { i, ms -> FileChapterMark(chapterName(i + 1), ms) }
    }
}

/**
 * Turns decoded 16-bit or float PCM into one loudness value (dBFS) per window. All channels count together.
 * Feed it samples in order; [levels] holds every finished window.
 */
class LevelMeter(sampleRate: Int, private val channels: Int, windowMs: Long) {
    private val samplesPerWindow: Long = (sampleRate.toLong() * channels * windowMs / 1000).coerceAtLeast(1)
    private var sumSquares = 0.0
    private var count = 0L
    private var out = FloatArray(INITIAL_WINDOWS)
    private var size = 0

    /** One sample, from -1 to 1. */
    fun add(sample: Float) {
        sumSquares += sample.toDouble() * sample
        count++
        if (count >= samplesPerWindow) flush()
    }

    fun addPcm16(sample: Short) = add(sample / 32768f)

    private fun flush() {
        val rms = sqrt(sumSquares / count)
        if (size == out.size) out = out.copyOf(out.size * 2)
        out[size++] = if (rms <= 1e-6) SILENT_DB else (20 * log10(rms)).toFloat()
        sumSquares = 0.0
        count = 0
    }

    /** Every finished window's loudness, in order. A last partial window is left out. */
    fun levels(): FloatArray = out.copyOf(size)

    private companion object {
        const val SILENT_DB = -120f
        const val INITIAL_WINDOWS = 4096
    }
}

/** Turns raw PCM bytes into samples from -1 to 1, for formats the platform has no buffer view for. */
object Pcm {
    /** One little-endian 24-bit sample from its three bytes. */
    fun packed24(b0: Byte, b1: Byte, b2: Byte): Float {
        val v = (b0.toInt() and 0xFF) or ((b1.toInt() and 0xFF) shl 8) or (b2.toInt() shl 16)
        return v / 8_388_608f
    }
}
