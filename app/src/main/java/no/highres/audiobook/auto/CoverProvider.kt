package no.highres.audiobook.auto

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.data.ImageShrink
import no.highres.audiobook.net.Http
import no.highres.audiobook.net.bytesCapped
import okhttp3.Request

/**
 * Lends book covers and podcast images to Android Auto, which can't read the app's files or load web images.
 * Read-only, and by book or podcast id only (never by path), so nothing else in the app's storage can be reached
 * through it.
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
                PODCAST_ART -> db.podcasts().get(id)?.imageUrl?.let { url -> cachedArt(app, id, url) }
                else -> null
            }
        }
    }

    /**
     * The feed's own podcast image, kept in the app's files: Android Auto shows browse artwork only from content
     * links, never from the web. Only a copy already on the phone is served: this runs on a thread the car is
     * waiting on, so a missing image is fetched in the background instead, and shows the next time the car asks.
     * A new image address in the feed gets a new file.
     */
    private fun cachedArt(app: AudiobookApp, podcastId: String, url: String): String? {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        val file = artFile(app.filesDir, podcastId, url)
        if (file.isFile && file.length() > 0) return file.path
        if (fetching.add(podcastId)) {
            app.container.appScope.launch(Dispatchers.IO) {
                try {
                    fetchArt(app.filesDir, podcastId, url)
                } finally {
                    fetching.remove(podcastId)
                }
            }
        }
        return null
    }

    private fun artFile(filesDir: File, podcastId: String, url: String) =
        File(File(filesDir, ART_DIR), "$podcastId-${version(url)}.img")

    private fun fetchArt(filesDir: File, podcastId: String, url: String) {
        val file = artFile(filesDir, podcastId, url)
        val dir = file.parentFile ?: return
        val request = Request.Builder().url(url).build()
        val bytes = runCatching {
            artClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return
                response.body.bytesCapped(MAX_ART_BYTES)
            }
        }.getOrNull() ?: return
        dir.mkdirs()
        // Older images of this podcast are no longer linked from anywhere.
        dir.listFiles { f -> f.name.startsWith("$podcastId-") }?.forEach { it.delete() }
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeBytes(bytes)
        ImageShrink.shrink(tmp)
        tmp.renameTo(file)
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

        /** The feed's image of [podcastId], fetched from [imageUrl] the first time the car asks for it. */
        fun podcastArtUri(podcastId: String, imageUrl: String): Uri =
            base().appendPath(PODCAST_ART).appendPath(podcastId).appendQueryParameter("v", version(imageUrl)).build()

        private const val PODCAST_ART = "podcast-art"
        private const val ART_DIR = "auto-art"

        /** Deletes the car's copy of a podcast's image, once the podcast is unsubscribed. */
        fun forgetArt(filesDir: File, podcastId: String) {
            File(filesDir, ART_DIR).listFiles { f -> f.name.startsWith("$podcastId-") }?.forEach { it.delete() }
        }

        /** Podcasts whose image is being fetched now, so the car asking twice fetches it once. */
        private val fetching: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private const val MAX_ART_BYTES = 15L * 1024 * 1024

        private val artClient by lazy {
            Http.base.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        private fun version(file: String) = Integer.toHexString(file.hashCode())

        private fun base() = Uri.Builder().scheme("content").authority(AUTHORITY)
    }
}
