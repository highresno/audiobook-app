package no.highres.audiobook.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import okhttp3.ResponseBody

/** A body bigger than the app will ever need, such as a broken link that streams forever. */
class TooLargeException(limit: Long) : IOException("The answer is larger than $limit bytes")

/** Reads at most [limit] bytes, so a wrong link can never fill the phone's memory. */
fun InputStream.readCapped(limit: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(BUFFER)
    var total = 0L
    while (true) {
        val n = read(buf)
        if (n < 0) break
        total += n
        if (total > limit) throw TooLargeException(limit)
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

fun ResponseBody.bytesCapped(limit: Long): ByteArray {
    val declared = contentLength()
    if (declared > limit) throw TooLargeException(limit)
    return byteStream().use { it.readCapped(limit) }
}

fun ResponseBody.stringCapped(limit: Long): String {
    val bytes = bytesCapped(limit)
    val charset = contentType()?.charset() ?: Charsets.UTF_8
    return String(bytes, charset)
}

/** Feeds of shows with thousands of episodes reach a few MB; nothing real comes near this. */
const val MAX_FEED_BYTES = 25L * 1024 * 1024

const val MAX_IMAGE_BYTES = 15L * 1024 * 1024

const val MAX_JSON_BYTES = 5L * 1024 * 1024

private const val BUFFER = 16 * 1024
