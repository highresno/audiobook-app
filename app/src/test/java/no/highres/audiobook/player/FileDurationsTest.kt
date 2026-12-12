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
    fun zeroLengthFileIsLearned() {
        val chapters = listOf(ch(0, 0, 0, 0), ch(1, 0, 0, 1))
        val first = FileDurations.relearn(listOf(0L, 0L), 0, 400_000L, chapters)!!
        val both = FileDurations.relearn(first.durations, 1, 500_000L, first.chapters)!!
        assertEquals(listOf(400_000L, 500_000L), both.durations)
        assertEquals(ch(0, 0, 400_000, 0), both.chapters[0])
        assertEquals(ch(1, 400_000, 900_000, 1), both.chapters[1])
    }

    @Test
    fun positionWaitsForUnknownLengths() {
        assertTrue(FileDurations.canPlace(listOf(0L, 0L), 0L))
        assertFalse(FileDurations.canPlace(listOf(0L, 0L), 100_000L))
        assertTrue(FileDurations.canPlace(listOf(400_000L, 0L), 100_000L))
        assertFalse(FileDurations.canPlace(listOf(400_000L, 0L), 500_000L))
        assertTrue(FileDurations.canPlace(listOf(400_000L, 500_000L), 2_000_000L))
    }
}
