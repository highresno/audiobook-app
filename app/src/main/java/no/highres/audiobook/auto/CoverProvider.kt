package no.highres.audiobook.auto

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import no.highres.audiobook.AudiobookApp

/**
 * Lends book covers and custom podcast images to Android Auto, which can't read the app's files. Read-only, and
 * by book or podcast id only (never by path), so nothing else in the app's storage can be reached through it.
 */
class CoverProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Covers are read-only")
        // Only Android Auto, the system and this app: another app can't look covers up by guessing ids.
        val ownPackage = context?.packageName.orEmpty()
        if (!TrustedCallers.allowed(callingPackage, ownPackage, trusted = false, uid = Binder.getCallingUid())) {
            throw SecurityException("Covers are only for Android Auto and the system")
        }
        val segments = uri.pathSegments
        if (segments.size != 2) throw FileNotFoundException(uri.toString())
        val (kind, id) = segments
        val path = runCatching { lookUp(kind, id) }.getOrNull() ?: throw FileNotFoundException(uri.toString())
        val file = File(path).canonicalFile
        val ctx = context ?: throw FileNotFoundException(uri.toString())
        // Only the app's own files: a path that somehow points elsewhere is refused.
        val inside = file.path.startsWith(ctx.filesDir.canonicalPath + File.separator)
        if (!inside || !file.isFile) throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun lookUp(kind: String, id: String): String? {
        val app = context?.applicationContext as? AudiobookApp ?: return null
        val db = app.container.db
        return runBlocking {
            when (kind) {
                BOOK -> db.books().get(id)?.coverPath
                PODCAST -> db.podcasts().get(id)?.customImagePath
                else -> null
            }
        }
    }

    override fun getType(uri: Uri): String = "image/*"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        0

    companion object {
        const val AUTHORITY = "no.highres.audiobook.covers"
        private const val BOOK = "book"
        private const val PODCAST = "podcast"

        /** [file] only versions the link, so the car shows a changed cover instead of its cached one. */
        fun bookUri(bookId: String, file: String): Uri =
            base().appendPath(BOOK).appendPath(bookId).appendQueryParameter("v", version(file)).build()

        fun podcastUri(podcastId: String, file: String): Uri =
            base().appendPath(PODCAST).appendPath(podcastId).appendQueryParameter("v", version(file)).build()

        private fun version(file: String) = Integer.toHexString(file.hashCode())

        private fun base() = Uri.Builder().scheme("content").authority(AUTHORITY)
    }
}
