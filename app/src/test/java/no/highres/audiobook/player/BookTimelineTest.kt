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
