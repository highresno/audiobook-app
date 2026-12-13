package no.highres.audiobook.data

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * An image picked or downloaded in an edit sheet, kept in the cache until Save. A picked image is copied at once,
 * because the permission to read it ends with the app's process; a path in the cache can be saved and read later.
 */
object PendingImage {
    private const val TAG = "PendingImage"
    private const val PREFIX = "pending-image-"
    private const val MAX_PICKED_BYTES = 30L * 1024 * 1024

    /** Copies a picked image into the cache. Null when it can't be read. */
    suspend fun copy(context: Context, key: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val target = file(context, key)
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> copyCapped(input, out) }
            } ?: return@runCatching null
            // Bigger than any real photo: not filling the phone with something that will never decode.
            if (!copied) {
                target.delete()
                return@runCatching null
            }
            ImageShrink.shrink(target)
            target.absolutePath
        }.onFailure { Log.w(TAG, "Couldn't copy the picked image", it) }.getOrNull()
    }

    /** Copies at most [MAX_PICKED_BYTES]. False when the source is bigger (the copy is then incomplete). */
    private fun copyCapped(input: java.io.InputStream, out: java.io.OutputStream): Boolean {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) return true
            total += n
            if (total > MAX_PICKED_BYTES) return false
            out.write(buf, 0, n)
        }
    }

    /** Keeps downloaded image bytes in the cache. Null when they can't be written. */
    suspend fun save(context: Context, key: String, bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        runCatching { file(context, key).apply { writeBytes(bytes) }.also(ImageShrink::shrink).absolutePath }
            .onFailure { Log.w(TAG, "Couldn't keep the image", it) }
            .getOrNull()
    }

    /** Reads a pending image, or null when it is gone (the cache was cleared). */
    suspend fun read(path: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { File(path).takeIf { it.exists() }?.readBytes() }.getOrNull()
    }

    suspend fun discard(path: String?) {
        if (path == null) return
        withContext(Dispatchers.IO) { runCatching { File(path).delete() } }
    }

    // A new name for every image, so a preview that is still showing is never overwritten underneath.
    private fun file(context: Context, key: String) =
        File(context.cacheDir, "$PREFIX$key-${System.currentTimeMillis()}")
}
