package no.highres.audiobook.data

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.importer.BookImporter

/** Changes the user makes to a book outside playback: details, cover, finished, delete. */
class BookEditor(private val context: Context, private val books: BookDao) {
    suspend fun saveDetails(id: String, title: String, author: String, series: String?, seriesIndex: Double?) {
        val b = books.get(id) ?: return
        books.update(
            b.copy(
                title = title.trim().ifEmpty { b.title },
                author = author.trim(),
                series = series?.trim()?.ifEmpty { null },
                seriesIndex = seriesIndex
            )
        )
    }

    /** Copies a picked image into the book folder and uses it as the cover. */
    suspend fun setCoverFromUri(id: String, uri: Uri) = withContext(Dispatchers.IO) {
        val b = books.get(id) ?: return@withContext
        val dir = BookImporter.bookDir(context, id).apply { mkdirs() }
        val target = File(dir, "cover-${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            ?: return@withContext
        b.coverPath?.let { old -> if (old.startsWith(dir.absolutePath)) File(old).delete() }
        books.update(b.copy(coverPath = target.absolutePath))
    }

    /** Saves downloaded image bytes as the cover. */
    suspend fun setCoverFromBytes(id: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val b = books.get(id) ?: return@withContext
        val dir = BookImporter.bookDir(context, id).apply { mkdirs() }
        val target = File(dir, "cover-${System.currentTimeMillis()}.jpg").apply { writeBytes(bytes) }
        b.coverPath?.let { old -> if (old.startsWith(dir.absolutePath)) File(old).delete() }
        books.update(b.copy(coverPath = target.absolutePath))
    }

    suspend fun setFinished(id: String, finished: Boolean) {
        val b = books.get(id) ?: return
        books.update(
            b.copy(
                status = when {
                    finished -> BookStatus.FINISHED
                    b.positionMs > 0 -> BookStatus.IN_PROGRESS
                    else -> BookStatus.NOT_STARTED
                }
            )
        )
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        books.delete(id)
        BookImporter.bookDir(context, id).deleteRecursively()
    }
}
