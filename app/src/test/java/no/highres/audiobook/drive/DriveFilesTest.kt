package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveFilesTest {
    @Test
    fun readsTrashedFlag() {
        val f = DriveFiles.parse(
            """{"id":"1","name":"a.mp3","md5Checksum":"abc","size":"42","trashed":true}"""
        )
        assertTrue(f.trashed)
        assertEquals(42L, f.size)
        assertEquals("abc", f.md5)
    }

    @Test
    fun missingTrashedMeansNotTrashed() {
        val f = DriveFiles.parse("""{"id":"1","name":"folder"}""")
        assertFalse(f.trashed)
        assertNull(f.md5)
        assertNull(f.size)
    }

    @Test
    fun parsesLists() {
        val files = DriveFiles.parseList(
            """{"files":[{"id":"1","name":"a","trashed":false},{"id":"2","name":"b","extra":1}]}"""
        )
        assertEquals(listOf("1", "2"), files.map { it.id })
        assertTrue(DriveFiles.parseList("{}").isEmpty())
    }
}
