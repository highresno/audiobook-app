package no.highres.audiobook.importer

import no.highres.audiobook.importer.BookGrouping.Entry
import org.junit.Assert.assertEquals
import org.junit.Test

class BookGroupingTest {
    private val big = BookGrouping.WHOLE_BOOK_BYTES * 2

    private fun folders(vararg paths: String, size: Long = 1_000) =
        BookGrouping.split(paths.map { Entry(it, size) }).map { it.folder }

    @Test
    fun aFolderOfFilesIsOneBook() {
        val groups = BookGrouping.split(listOf(Entry("01.mp3", 1), Entry("02.mp3", 1)))
        assertEquals(listOf(BookGrouping.Group("", listOf("01.mp3", "02.mp3"))), groups)
    }

    @Test
    fun discFoldersBelongToTheBookAboveThem() {
        assertEquals(listOf(""), folders("CD1/01.mp3", "CD2/01.mp3", "Disc 3/01.mp3"))
        assertEquals(listOf("Dune"), folders("Dune/CD1/01.mp3", "Dune/CD2/01.mp3"))
        assertEquals(listOf("Dune"), folders("Dune - CD1/01.mp3", "Dune - CD2/01.mp3"))
        assertEquals(listOf(""), folders("Part one/01.mp3", "Part two/01.mp3"))
    }

    @Test
    fun everyOtherSubfolderIsItsOwnBook() {
        assertEquals(listOf("Dune", "Emma"), folders("Dune/01.mp3", "Dune/02.mp3", "Emma/01.mp3"))
        assertEquals(listOf("Herbert/Dune", "Herbert/Emma"), folders("Herbert/Dune/01.mp3", "Herbert/Emma/01.mp3"))
    }

    @Test
    fun severalWholeBookFilesAreSeveralBooks() {
        assertEquals(listOf("Dune.m4b", "Emma.m4b"), folders("Dune.m4b", "Emma.m4b", size = big))
    }

    @Test
    fun smallFilesAndNumberedHalvesStayOneBook() {
        assertEquals(listOf(""), folders("Opening.m4b", "The end.m4b"))
        assertEquals(listOf(""), folders("Dune 1.m4b", "Dune 2.m4b", size = big))
        assertEquals(listOf(""), folders("Dune.m4b", "Emma.mp3", size = big))
    }

    @Test
    fun titlesThatStartLikeADiscAreBooks() {
        assertEquals(
            listOf("Delirium", "Discworld", "Party", "Delta"),
            folders("Delirium/1.mp3", "Discworld/1.mp3", "Party/1.mp3", "Delta/1.mp3")
        )
    }

    @Test
    fun largeNumberedFilesAreOneBookUnlessEachIsHoursLong() {
        val names = arrayOf("01 - The Shire.m4b", "02 - Rivendell.m4b")
        assertEquals(listOf(""), folders(*names, size = big))
        assertEquals(names.toList(), folders(*names, size = BookGrouping.WHOLE_NUMBERED_BOOK_BYTES))
        assertEquals(listOf(""), folders("Part one.m4b", "Part two.m4b", size = BookGrouping.WHOLE_NUMBERED_BOOK_BYTES))
    }
}
