package no.highres.audiobook.player

import no.highres.audiobook.data.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileDurationsTest {
    private fun ch(index: Int, start: Long, end: Long, file: Int) = Chapter("b", index, "C$index", start, end, file)

    @Test
    fun smallDifferencesAreIgnored() {
        assertNull(FileDurations.relearn(listOf(600_000L), 0, 600_400L, emptyList()))
        assertNull(FileDurations.relearn(listOf(600_000L), 0, 0L, emptyList()))
        assertNull(FileDurations.relearn(listOf(600_000L), 3, 700_000L, emptyList()))
    }

    @Test
    fun longerFileMovesLaterChapters() {
        val chapters = listOf(ch(0, 0, 600_000, 0), ch(1, 600_000, 1_200_000, 1))
        val r = FileDurations.relearn(listOf(600_000L, 600_000L), 0, 660_000L, chapters)!!
        assertEquals(listOf(660_000L, 600_000L), r.durations)
        assertEquals(ch(0, 0, 660_000, 0), r.chapters[0])
        assertEquals(ch(1, 660_000, 1_260_000, 1), r.chapters[1])
        // Resume at 10:30 inside the first file now stays in the first file.
        assertEquals(0 to 630_000L, BookTimeline(r.durations).toFile(630_000L))
    }

    @Test
    fun shorterFileClampsItsOwnChapters() {
        val chapters = listOf(ch(0, 0, 300_000, 0), ch(1, 300_000, 600_000, 0), ch(2, 600_000, 900_000, 1))
        val r = FileDurations.relearn(listOf(600_000L, 300_000L), 0, 500_000L, chapters)!!
        assertEquals(ch(1, 300_000, 500_000, 0), r.chapters[1])
        assertEquals(ch(2, 500_000, 800_000, 1), r.chapters[2])
    }

    @Test
    fun chapterPastTheNewEndIsDroppedAndTheRestNumberedAgain() {
        val chapters = listOf(
            ch(0, 0, 300_000, 0),
            ch(1, 300_000, 900_000, 0),
            ch(2, 900_000, 1_000_000, 0),
            ch(3, 1_000_000, 1_600_000, 1)
        )
        val r = FileDurations.relearn(listOf(1_000_000L, 600_000L), 0, 800_000L, chapters)!!
        assertEquals(
            listOf(ch(0, 0, 300_000, 0), ch(1, 300_000, 800_000, 0), ch(3, 800_000, 1_400_000, 1).copy(index = 2)),
            r.chapters
        )
    }

    @Test
    fun aFileKeepsAtLeastOneChapter() {
        val chapters = listOf(ch(0, 0, 100_000, 0), ch(1, 900_000, 1_000_000, 1))
        val r = FileDurations.relearn(listOf(1_000_000L, 0L), 1, 0L, chapters)
        assertNull(r)
        val shrunk = FileDurations.relearn(listOf(100_000L, 900_000L), 0, 50_000L, listOf(ch(0, 0, 100_000, 0)))!!
        assertEquals(listOf(ch(0, 0, 50_000, 0)), shrunk.chapters)
    }

    @Test
    fun zeroLengthFileIsLearned() {
        val chapters = listOf(ch(0, 0, 0, 0), ch(1, 0, 0, 1))
        val first = FileDurations.relearn(listOf(0L, 0L), 0, 400_000L, chapters)!!
        val both = FileDurations.relearn(first.durations, 1, 500_000L, first.chapters)!!
        assertEquals(listOf(400_000L, 500_000L), both.durations)
        assertEquals(ch(0, 0, 400_000, 0), both.chapters[0])
        assertEquals(ch(1, 400_000, 900_000, 1), both.chapters[1])
    }

    @Test
    fun anUnbelievableMeasurementLeavesChaptersAlone() {
        // A cut-off or damaged file measures far shorter than the book really is: nothing is learned from it.
        val chapters = listOf(ch(0, 0, 1_800_000, 0), ch(1, 1_800_000, 3_600_000, 0))
        assertNull(FileDurations.relearn(listOf(3_600_000L), 0, 1_000_000L, chapters))
        assertNull(FileDurations.relearn(listOf(3_600_000L), 0, 8_000_000L, chapters))
        // A usual VBR correction still applies.
        assertEquals(listOf(3_000_000L), FileDurations.relearn(listOf(3_600_000L), 0, 3_000_000L, chapters)!!.durations)
        // An unknown length takes any measurement.
        assertTrue(FileDurations.believable(0L, 1L))
        assertFalse(FileDurations.believable(600_000L, 0L))
    }

    @Test
    fun positionWaitsForUnknownLengths() {
        assertTrue(FileDurations.canPlace(listOf(0L, 0L), 0L))
        assertFalse(FileDurations.canPlace(listOf(0L, 0L), 100_000L))
        assertTrue(FileDurations.canPlace(listOf(400_000L, 0L), 100_000L))
        assertFalse(FileDurations.canPlace(listOf(400_000L, 0L), 500_000L))
        assertTrue(FileDurations.canPlace(listOf(400_000L, 0L), 400_000L))
        assertTrue(FileDurations.canPlace(listOf(400_000L, 500_000L), 2_000_000L))
    }

    @Test
    fun remapKeepsASpotInTheSameFile() {
        val old = listOf(100_000L, 200_000L, 300_000L)
        val longer = listOf(100_000L, 260_000L, 300_000L)
        // Before the corrected file: unchanged.
        assertEquals(50_000L, FileDurations.remap(old, longer, 50_000L))
        // In the corrected file: same offset.
        assertEquals(150_000L, FileDurations.remap(old, longer, 150_000L))
        // In a later file: moves with it.
        assertEquals(410_000L, FileDurations.remap(old, longer, 350_000L))
        // A spot past the new end of a shorter file goes to its end.
        val shorter = listOf(100_000L, 150_000L, 300_000L)
        assertEquals(250_000L, FileDurations.remap(old, shorter, 290_000L))
        // An unknown (0) length learned later: a bookmark at its start keeps its offset.
        assertEquals(100_000L, FileDurations.remap(listOf(100_000L, 0L), listOf(100_000L, 50_000L), 100_000L))
    }

    @Test
    fun firstUnknownFileIsWhereMeasuringStarts() {
        assertEquals(1, FileDurations.firstUnknown(listOf(60_000L, 0L, 0L)))
        assertEquals(0, FileDurations.firstUnknown(listOf(0L, 60_000L)))
        assertEquals(0, FileDurations.firstUnknown(listOf(60_000L, 60_000L)))
    }
}
