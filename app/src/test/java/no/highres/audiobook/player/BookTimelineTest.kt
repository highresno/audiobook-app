package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Test

class BookTimelineTest {
    private val t = BookTimeline(listOf(1_000, 2_000, 3_000))

    @Test
    fun mapsBookToFile() {
        assertEquals(0 to 500L, t.toFile(500))
        assertEquals(1 to 0L, t.toFile(1_000))
        assertEquals(2 to 1_500L, t.toFile(4_500))
        assertEquals(2 to 3_000L, t.toFile(99_000))
    }

    @Test
    fun staysInAFileOfUnknownLength() {
        assertEquals(0 to 0L, BookTimeline(listOf(0, 0, 0)).toFile(0))
        val gap = BookTimeline(listOf(400_000, 0, 500_000))
        assertEquals(1 to 0L, gap.toFile(400_000))
        assertEquals(0 to 399_000L, gap.toFile(399_000))
        // Nothing is known past an unknown file, so the position stays in it.
        assertEquals(1 to 200_000L, gap.toFile(600_000))
    }

    @Test
    fun mapsFileToBook() {
        assertEquals(3_500L, t.toBook(2, 500))
        assertEquals(6_000L, t.totalMs)
    }

    @Test
    fun findsChapter() {
        assertEquals(0, chapterAt(listOf(0, 1_000, 5_000), 999))
        assertEquals(2, chapterAt(listOf(0, 1_000, 5_000), 5_000))
    }
}
