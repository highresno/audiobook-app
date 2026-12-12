package no.highres.audiobook.importer

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceChaptersTest {
    private val window = 100L
    private val minute = 60_000L

    /** Loudness per window: speech-like level, with quiet gaps of [gapMs] starting at [gapsAtMs]. */
    private fun levels(totalMs: Long, gapsAtMs: List<Long>, gapMs: Long, speechDb: Float = -20f): FloatArray =
        FloatArray((totalMs / window).toInt()) { i ->
            val t = i * window
            if (gapsAtMs.any { t >= it && t < it + gapMs }) -70f else speechDb
        }

    @Test
    fun splitsAtLongPauses() {
        val total = 60 * minute
        val gaps = listOf(12 * minute, 31 * minute, 47 * minute)
        val breaks = SilenceChapters.breaks(levels(total, gaps, 3_000), window, total)
        assertEquals(gaps.map { it + 3_000 - SilenceChapters.LEAD_IN_MS }, breaks)
    }

    @Test
    fun shortPausesBetweenSentencesAreNotChapters() {
        val total = 60 * minute
        val sentencePauses = (1 until 600).map { it * 6_000L }
        assertTrue(SilenceChapters.breaks(levels(total, sentencePauses, 800), window, total).isEmpty())
    }

    @Test
    fun chaptersAreNeverTooShortAndTheLongestPausesWin() {
        val total = 60 * minute
        // Two pauses one minute apart: only the longer one becomes a chapter break.
        val l = levels(total, listOf(20 * minute), 2_500).also { base ->
            val longer = levels(total, listOf(21 * minute), 5_000)
            for (i in base.indices) if (longer[i] < base[i]) base[i] = longer[i]
        }
        assertEquals(listOf(21 * minute + 5_000 - SilenceChapters.LEAD_IN_MS), SilenceChapters.breaks(l, window, total))
    }

    @Test
    fun noBreaksNearTheStartOrEnd() {
        val total = 60 * minute
        val breaks = SilenceChapters.breaks(levels(total, listOf(2 * minute, 58 * minute), 4_000), window, total)
        assertTrue(breaks.isEmpty())
    }

    @Test
    fun shortFilesStayOneChapter() {
        val total = 20 * minute
        assertTrue(SilenceChapters.breaks(levels(total, listOf(10 * minute), 4_000), window, total).isEmpty())
        assertTrue(SilenceChapters.evenBreaks(total).isEmpty())
    }

    @Test
    fun evenPartsWhenNothingIsFound() {
        assertEquals(listOf(30 * minute), SilenceChapters.evenBreaks(60 * minute))
        assertEquals(19, SilenceChapters.evenBreaks(10 * 60 * minute).size)
    }

    @Test
    fun noisyRecordingsUseTheirOwnQuietLevel() {
        val total = 60 * minute
        // Room noise at -48 dB in the pauses, speech at -18 dB.
        val l = levels(total, listOf(25 * minute), 3_000, speechDb = -18f).map { if (it < -60f) -48f else it }
        val noisy = l.toFloatArray()
        assertEquals(1, SilenceChapters.breaks(noisy, window, total).size)
    }

    @Test
    fun marksNameChaptersInOrder() {
        val marks = SilenceChapters.marks(listOf(10 * minute, 20 * minute))
        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 3"), marks.map { it.title })
        assertEquals(listOf(0L, 10 * minute, 20 * minute), marks.map { it.startMs })
    }

    @Test
    fun levelMeterMeasuresToneAndSilence() {
        val rate = 8_000
        val meter = LevelMeter(rate, channels = 1, windowMs = 100)
        // 0.5 s of a full-scale sine, then 0.5 s of silence.
        repeat(rate / 2) { meter.add(sin(2 * PI * 440 * it / rate).toFloat()) }
        repeat(rate / 2) { meter.addPcm16(0) }
        val levels = meter.levels()
        assertEquals(10, levels.size)
        // A full-scale sine is about -3 dBFS.
        assertEquals(-3f, levels[0], 0.5f)
        assertTrue(levels[9] < -100f)
    }

    @Test
    fun levelMeterCountsAllChannels() {
        val meter = LevelMeter(1_000, channels = 2, windowMs = 100)
        repeat(200) { meter.add(0.1f) }
        assertEquals(1, meter.levels().size)
        assertEquals(-20f, meter.levels()[0], 0.01f)
    }

    @Test
    fun packed24BitSamplesAreReadLittleEndianAndSigned() {
        assertEquals(0f, Pcm.packed24(0, 0, 0), 0f)
        assertEquals(0.5f, Pcm.packed24(0, 0, 0x40), 1e-6f)
        assertEquals(-1f, Pcm.packed24(0, 0, 0x80.toByte()), 1e-6f)
        assertEquals(-1f / 8_388_608f, Pcm.packed24(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()), 1e-9f)
    }
}
