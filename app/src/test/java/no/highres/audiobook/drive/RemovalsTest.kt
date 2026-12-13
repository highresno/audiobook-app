package no.highres.audiobook.drive

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovalsTest {
    private fun tempFile(): File = File(Files.createTempDirectory("removals").toFile(), "removed.json")

    private fun removal(id: String, at: Long = 1_000L) = SnapshotRemoval(SnapshotRemoval.BOOK, id, "", at)

    @Test
    fun aRemovalAddedWhileABackupPrunesIsKept() {
        val removals = Removals(tempFile())
        removals.add(removal("old"))
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val backup = thread {
            removals.update { list ->
                inside.countDown()
                release.await(5, TimeUnit.SECONDS)
                list.filterNot { it.id == "old" }
            }
        }
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        // A delete on another thread while the backup is in the middle of its prune.
        val delete = thread { removals.add(removal("new", at = 2_000L)) }
        release.countDown()
        backup.join()
        delete.join()
        assertEquals(listOf("new"), removals.load().map { it.id })
    }

    @Test
    fun updateThatChangesNothingLeavesTheFileAlone() {
        val file = tempFile()
        val removals = Removals(file)
        removals.add(removal("a"))
        val stamp = file.lastModified()
        file.setLastModified(stamp - 10_000)
        removals.update { it }
        assertEquals(stamp - 10_000, file.lastModified())
    }

    @Test
    fun carriedBooksUpdateKeepsBooksAddedMeanwhile() {
        val carried = CarriedBooks(File(Files.createTempDirectory("carried").toFile(), "carried.json"))
        val book = SnapshotBook(
            id = "b1",
            title = "One",
            author = "A",
            durationMs = 1_000L,
            positionMs = 0L,
            speed = 1f,
            skipSilence = false,
            voiceBoost = false,
            status = "BACKED_UP",
            addedAt = 1L,
            files = emptyList(),
            chapters = emptyList()
        )
        carried.save(listOf(book))
        val kept = carried.update { list -> list + book.copy(id = "b2") }
        assertEquals(listOf("b1", "b2"), kept.map { it.id })
        assertEquals(listOf("b1", "b2"), carried.load().map { it.id })
    }
}
