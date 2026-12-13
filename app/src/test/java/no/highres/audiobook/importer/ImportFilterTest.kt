package no.highres.audiobook.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportFilterTest {
    @Test
    fun appleDoubleAndHiddenFilesAreSkipped() {
        assertFalse(ImportFilter.isBookAudio("._01.mp3", 4096))
        assertFalse(ImportFilter.isBookAudio(".trashed-1700000000-02.mp3", 40_000_000))
        assertFalse(ImportFilter.isBookAudio(".hidden.m4b", 0))
    }

    @Test
    fun tinyAudioFilesAreSkippedButUnknownSizesKept() {
        assertFalse(ImportFilter.isBookAudio("01.mp3", 4096))
        assertTrue(ImportFilter.isBookAudio("01.mp3", 0))
        assertTrue(ImportFilter.isBookAudio("01.mp3", 5_000_000))
    }

    @Test
    fun onlyAudioExtensionsCount() {
        assertTrue(ImportFilter.isBookAudio("Book.M4B", 300_000_000))
        assertFalse(ImportFilter.isBookAudio("cover.jpg", 300_000))
        assertFalse(ImportFilter.isBookAudio("notes.txt", 30_000))
    }

    @Test
    fun hiddenFoldersAreSkipped() {
        assertTrue(ImportFilter.isHidden("__MACOSX"))
        assertTrue(ImportFilter.isHidden(".Trashes"))
        assertFalse(ImportFilter.isHidden("CD 1"))
    }

    @Test
    fun aFileNameCanNeverSteerTheCopyPath() {
        assertEquals("m4b", ImportFilter.safeExtension("Book.M4B"))
        assertEquals("mp3", ImportFilter.safeExtension("x./../../f"))
        assertEquals("mp3", ImportFilter.safeExtension("no extension"))
        assertEquals("mp3", ImportFilter.safeExtension("evil.mp3/../../x"))
    }
}
