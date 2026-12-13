package no.highres.audiobook.podcast

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fills a `.part` file with one episode over HTTP. A part file is only continued when the server proves it is the
 * same file (same address, If-Range on its ETag or date, a Content-Range that starts where the file stops);
 * otherwise it starts over. A body without a length is checked once by asking for what would follow it.
 *
 * Kept apart from the worker so the whole request loop can be tested against a fake server.
 */
class EpisodeFetch(private val http: OkHttpClient, private val userAgent: String) {
    /**
     * Downloads [url] into [part], keeping what is known about it in [metaFile]. [onProgress] gets 0..1 whenever a
     * new whole percent arrives (only when the size is known). Throws [IOException] when the download can't finish.
     */
    suspend fun download(url: String, part: File, metaFile: File, onProgress: (Float) -> Unit = {}) {
        var verifying = false
        var restarts = 0
        repeat(MAX_ROUNDS) {
            var meta = PartMeta.read(metaFile)
            val have = part.length()
            val range = PartialDownload.resumeHeaders(meta, url, have)
            if (range == null) {
                // The body before had no length and nothing lets us ask the server about the same file:
                // what arrived is all there is. Keep it (deleting it here threw the finished episode away).
                if (verifying) return
                // Can't be continued safely: start from the first byte.
                part.delete()
                meta = null
            }
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .apply { range?.forEach { (k, v) -> header(k, v) } }
                .build()
            val asked = range != null
            val haveNow = if (asked) have else 0L
            var finished = false
            http.newCall(request).execute().use { r ->
                // A Wi-Fi login page or a host's error page arrives as "200 text/html": never save it as audio.
                if (r.isSuccessful && looksLikePage(r.header("Content-Type"))) {
                    throw IOException("The host sent a web page, not audio")
                }
                val outcome = PartialDownload.outcome(
                    code = r.code,
                    asked = asked,
                    have = haveNow,
                    meta = meta,
                    contentRange = r.header("Content-Range"),
                    verifying = verifying,
                    etag = r.header("ETag"),
                    lastModified = r.header("Last-Modified"),
                    length = r.body.contentLength()
                ) ?: throw IOException("HTTP ${r.code}")
                when (outcome) {
                    PartOutcome.COMPLETE -> {
                        // Includes a server that ignores Range but shows the same version: the body isn't read.
                        finished = true
                        return@use
                    }

                    PartOutcome.RESTART -> {
                        part.delete()
                        metaFile.delete()
                        if (++restarts > 1) throw IOException("The server's file keeps changing")
                        verifying = false
                        return@use
                    }

                    PartOutcome.REPLACE -> {
                        val length = r.body.contentLength()
                        val fresh = PartMeta(
                            url,
                            r.header("ETag"),
                            r.header("Last-Modified"),
                            if (length >
                                0
                            ) {
                                length
                            } else {
                                -1
                            }
                        )
                        meta = fresh
                        metaFile.writeText(fresh.encode())
                    }

                    PartOutcome.APPEND -> Unit
                }
                val append = outcome == PartOutcome.APPEND
                val rangeTotal = PartialDownload.contentRange(r.header("Content-Range"))?.second
                val total = when {
                    append -> rangeTotal ?: meta?.total?.takeIf { it > 0 } ?: -1L
                    else -> meta?.total ?: -1L
                }
                var done = if (append) haveNow else 0L
                var lastPercent = -1
                r.body.byteStream().use { input ->
                    FileOutputStream(part, append).use { out ->
                        val buf = ByteArray(BUFFER)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val percent = (done * 100 / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(done.toFloat() / total)
                                }
                            }
                        }
                    }
                }
                if (total > 0) {
                    if (done < total) throw IOException("Download cut short")
                    finished = true
                } else {
                    // No length given: a cut-off body looks like a finished one. Ask once for what would follow.
                    verifying = true
                }
            }
            if (finished) return
        }
        // Still unproven after several rounds: keep what arrived rather than loop.
        if (!verifying) throw IOException("Download did not finish")
    }

    companion object {
        private const val BUFFER = 64 * 1024
        private const val MAX_ROUNDS = 4

        /** True for a text or HTML answer, which is never an episode. A missing type is given the benefit of doubt. */
        fun looksLikePage(contentType: String?): Boolean {
            val type = contentType?.substringBefore(';')?.trim()?.lowercase() ?: return false
            return type.startsWith("text/") || type.startsWith("application/xhtml")
        }
    }
}
