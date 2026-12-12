package no.highres.audiobook.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderCoverTest {
    @Test
    fun coverNamesWinInOrder() {
        assertEquals("cover.jpg", FolderCover.pick(listOf("01.mp3", "folder.jpg", "cover.jpg")))
        assertEquals("Folder.JPG", FolderCover.pick(listOf("01.mp3", "Folder.JPG", "back.jpg")))
        assertEquals("AlbumArtSmall.jpg", FolderCover.pick(listOf("AlbumArtSmall.jpg", "notes.txt")))
    }

    @Test
    fun theTopFolderWinsOverSubfolders() {
        assertEquals("cover.png", FolderCover.pick(listOf("cd1/cover.jpg", "cover.png")))
        assertEquals("cd1/cover.jpg", FolderCover.pick(listOf("cd1/cover.jpg", "cd1/01.mp3")))
    }

    @Test
    fun aSingleImageAtTheTopIsTheCover() {
        assertEquals("scan.jpeg", FolderCover.pick(listOf("01.mp3", "scan.jpeg")))
        assertNull(FolderCover.pick(listOf("01.mp3", "a.jpg", "b.jpg")))
        assertNull(FolderCover.pick(listOf("01.mp3", "cd1/scan.jpg")))
        assertNull(FolderCover.pick(listOf("01.mp3", "02.mp3")))
    }
}
