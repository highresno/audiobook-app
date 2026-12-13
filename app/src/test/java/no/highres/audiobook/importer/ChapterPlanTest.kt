package no.highres.audiobook.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterPlanTest {
    @Test
    fun oneChapterPerFileWithoutMarks() {
        val chapters = ChapterPlan.build(
            listOf(ImportedFile("01 - Arrival.mp3", 1000), ImportedFile("02 - Departure.mp3", 2000))
        )
        assertEquals(
            listOf(PlannedChapter("Arrival", 0, 1000, 0), PlannedChapter("Departure", 1000, 3000, 1)),
            chapters
        )
    }

    @Test
    fun keepsEmbeddedMarksAndAddsLeadingChapter() {
        val chapters = ChapterPlan.build(
            listOf(
                ImportedFile(
                    "book.m4b",
                    10_000,
                    listOf(FileChapterMark("One", 2_000), FileChapterMark("Two", 6_000))
                )
            )
        )
        assertEquals(
            listOf(
                PlannedChapter("book", 0, 2_000, 0),
                PlannedChapter("One", 2_000, 6_000, 0),
                PlannedChapter("Two", 6_000, 10_000, 0)
            ),
            chapters
        )
    }

    @Test
    fun fileNameTitles() {
        assertEquals("The Long Road", ChapterPlan.titleFromFileName("03 - The Long Road.mp3"))
        assertEquals("07", ChapterPlan.titleFromFileName("07.mp3"))
    }

    @Test
    fun firstMarkJustAfterZeroIsTheStart() {
        val chapters = ChapterPlan.build(
            listOf(
                ImportedFile(
                    "book.m4b",
                    10_000,
                    listOf(FileChapterMark("One", 300), FileChapterMark("Two", 6_000))
                )
            )
        )
        assertEquals(
            listOf(PlannedChapter("One", 0, 6_000, 0), PlannedChapter("Two", 6_000, 10_000, 0)),
            chapters
        )
    }

    @Test
    fun folderBooksAreNamedAfterAlbumThenFolder() {
        assertEquals("Album", ChapterPlan.bookTitle("Album", "01 Chapter One", "Folder", "01.mp3"))
        assertEquals("Folder", ChapterPlan.bookTitle(null, "01 Chapter One", "Folder", "01.mp3"))
        assertEquals("01 Chapter One", ChapterPlan.bookTitle(" ", "01 Chapter One", "", "01.mp3"))
        assertEquals("Intro", ChapterPlan.bookTitle(null, null, "", "01 - Intro.mp3"))
    }

    @Test
    fun singleFilesUseAlbumThenTitleThenFileName() {
        assertEquals("Album", ChapterPlan.bookTitle("Album", "Title", null, "x.m4b"))
        assertEquals("Title", ChapterPlan.bookTitle(null, "Title", null, "x.m4b"))
        assertEquals("The Book", ChapterPlan.bookTitle(null, null, null, "The Book.m4b"))
    }
}
