package no.highres.audiobook.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.drive.Removals
import no.highres.audiobook.drive.SnapshotRemoval
import no.highres.audiobook.importer.BookImporter

/** Changes the user makes to a book outside playback: details, cover, finished, delete. */
class BookEditor(private val context: Context, private val books: BookDao) {
    suspend fun saveDetails(
        id: String,
        title: String,
        author: String,
        series: String?,
        seriesIndex: Double?,
        genre: String? = null
    ) {
        val b = books.get(id) ?: return
        books.setDetails(
            id,
            title.trim().ifEmpty { b.title },
            author.trim(),
            series?.trim()?.ifEmpty { null },
            seriesIndex
        )
        // Blank is a real answer ("no genre"), so the lookup never fills it in again behind the listener's back.
        if (genre != null && genre.trim() != b.genre.orEmpty()) books.setGenre(id, genre.trim())
    }

    /** Saves image bytes (picked or downloaded) as the cover. */
    suspend fun setCoverFromBytes(id: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val b = books.get(id) ?: return@withContext
        val dir = BookImporter.bookDir(context, id).apply { mkdirs() }
        val target = File(dir, "cover-${System.currentTimeMillis()}.jpg").apply { writeBytes(bytes) }
        b.coverPath?.let { old -> if (old.startsWith(dir.absolutePath)) File(old).delete() }
        books.setCover(id, target.absolutePath)
    }

    suspend fun setFinished(id: String, finished: Boolean, keepPlace: Boolean = false) {
        val b = books.get(id) ?: return
        // "Not finished" on a book that played to the end starts it over, or Play would end it again at once.
        val nearEnd = b.durationMs > 0 && b.positionMs >= b.durationMs - BOOK_NEAR_END_MS
        if (!finished && !keepPlace && nearEnd) books.setPosition(id, 0)
        books.setStatus(id, if (finished) BookStatus.FINISHED else statusWhenNotFinished(b.positionMs, b.durationMs))
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val b = books.get(id)
        // Remembered in library.json, so another phone's backup never brings the book back.
        Removals.of(context.filesDir).add(
            SnapshotRemoval(SnapshotRemoval.BOOK, id, b?.sourceKey.orEmpty(), System.currentTimeMillis())
        )
        books.delete(id)
        BookImporter.bookDir(context, id).deleteRecursively()
    }
}
