package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeIdTest {
    @Test
    fun appIdsAreSafe() {
        assertTrue(LibrarySnapshotJson.isSafeId("3f2c1a9e-7b44-4c1e-9d2a-0b1c2d3e4f50"))
        assertTrue(LibrarySnapshotJson.isSafeId("pod_0123456789abcdef"))
    }

    @Test
    fun pathTricksAreRejected() {
        listOf("", "..", "../../shared_prefs", "a/b", "a\\b", "book.1", " id", "x".repeat(200)).forEach {
            assertFalse(it, LibrarySnapshotJson.isSafeId(it))
        }
    }

    @Test
    fun restoreSkipsBooksWithUnsafeIds() {
        val file = SnapshotFile(index = 0, name = "a.mp3", sizeBytes = 1, durationMs = 1, md5 = "m", driveFileId = "d")
        val good = SnapshotBook(
            id = "good-id",
            title = "Good",
            author = "",
            durationMs = 1,
            positionMs = 0,
            speed = 1f,
            skipSilence = false,
            voiceBoost = false,
            status = "NOT_STARTED",
            addedAt = 0,
            files = listOf(file),
            chapters = emptyList()
        )
        val bad = good.copy(id = "../evil")
        val restorable = LibrarySnapshotJson.restorable(LibrarySnapshot(savedAt = 1, books = listOf(good, bad)))
        assertEquals(listOf("good-id"), restorable.map { it.id })
    }
}
