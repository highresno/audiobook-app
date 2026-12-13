package no.highres.audiobook.podcast

import java.io.File

/**
 * What the app knows about a half-downloaded episode, kept next to its `.part` file. A resume is only safe when
 * the server still has the same file: the same address and the same version (ETag or Last-Modified), so the bytes
 * that follow belong to what is already on the phone. Podcast hosts insert ads per request and move files,
 * and stitching two versions together gives an episode that glitches and seeks wrongly.
 */
data class PartMeta(
    val url: String,
    val etag: String? = null,
    val lastModified: String? = null,
    /** The whole episode's size in bytes, or -1 while the server hasn't said. */
    val total: Long = -1
) {
    /** The value for If-Range: the server then sends the rest only if the file is unchanged, else all of it. */
    val validator: String? get() = etag?.takeUnless { it.startsWith("W/") } ?: lastModified

    fun encode(): String = listOf(url, etag.orEmpty(), lastModified.orEmpty(), total.toString()).joinToString("\n")

    companion object {
        fun decode(text: String): PartMeta? {
            val lines = text.split("\n")
            if (lines.size < 4 || lines[0].isBlank()) return null
            return PartMeta(
                url = lines[0],
                etag = lines[1].ifBlank { null },
                lastModified = lines[2].ifBlank { null },
                total = lines[3].toLongOrNull() ?: -1
            )
        }

        fun read(file: File): PartMeta? = runCatching { decode(file.readText()) }.getOrNull()
    }
}

/** How to treat the server's answer to a download request. */
enum class PartOutcome {
    /** The server continues where the part file stops: append. */
    APPEND,

    /** The server sends the whole file: write it from the start. */
    REPLACE,

    /** The part file already holds the whole episode. */
    COMPLETE,

    /** The answer doesn't fit what is on the phone: throw the part file away and start over. */
    RESTART
}

object PartialDownload {
    /**
     * The Range headers for a resume, or null to start from the first byte: nothing on the phone yet, the address
     * changed since (a feed refresh can rewrite it), or nothing proves the server's file is the same one.
     */
    fun resumeHeaders(meta: PartMeta?, url: String, have: Long): Map<String, String>? {
        if (have <= 0 || meta == null || meta.url != url) return null
        val validator = meta.validator ?: return null
        return mapOf("Range" to "bytes=$have-", "If-Range" to validator)
    }

    /** Reads `Content-Range: bytes 100-199/1000` as start 100 and total 1000 (null when the total is unknown). */
    fun contentRange(header: String?): Pair<Long, Long?>? {
        val m = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(header ?: return null) ?: return null
        val start = m.groupValues[1].toLongOrNull() ?: return null
        return start to m.groupValues[3].toLongOrNull()
    }

    /**
     * Decides what an answer means for a part file of [have] bytes. [asked] says whether a range was asked for.
     * A 206 must start exactly where the part file stops, and its total must match the one seen before; a 416 only
     * means "already complete" when the part file is exactly the size the server gave earlier.
     */
    fun outcome(
        code: Int,
        asked: Boolean,
        have: Long,
        meta: PartMeta?,
        contentRange: String?,
        /** The body before had no length: this request only checks that nothing more follows. */
        verifying: Boolean = false,
        /** The answer's ETag and Last-Modified, to spot a server that ignores Range but has the same file. */
        etag: String? = null,
        lastModified: String? = null,
        /** The answer's body length, or -1 when it has none. */
        length: Long = -1
    ): PartOutcome? = when {
        code == HTTP_PARTIAL && asked -> {
            val range = contentRange(contentRange)
            val knownTotal = meta?.total?.takeIf { it > 0 }
            when {
                range == null || range.first != have -> PartOutcome.RESTART
                knownTotal != null && range.second != null && range.second != knownTotal -> PartOutcome.RESTART
                else -> PartOutcome.APPEND
            }
        }

        code == HTTP_RANGE_NOT_SATISFIABLE && asked -> when {
            verifying -> PartOutcome.COMPLETE
            meta != null && meta.total > 0 && have == meta.total -> PartOutcome.COMPLETE
            else -> PartOutcome.RESTART
        }

        // Checking a body that had no length, the server ignored Range and sent the whole file again. When it is
        // the same version (and not a known different size), what is on the phone is already all of it:
        // don't download the episode once more.
        code in 200..299 && code != HTTP_PARTIAL && verifying && asked &&
            sameVersion(meta, etag, lastModified) && (length < 0 || length == have) -> PartOutcome.COMPLETE

        code in 200..299 && code != HTTP_PARTIAL -> PartOutcome.REPLACE

        // A 206 nobody asked for can't be placed in the file.
        code == HTTP_PARTIAL -> PartOutcome.RESTART

        else -> null
    }

    /** True when the answer's strong ETag, or else its Last-Modified, is the one the part file was saved with. */
    fun sameVersion(meta: PartMeta?, etag: String?, lastModified: String?): Boolean {
        if (meta == null) return false
        val strong = meta.etag?.takeUnless { it.startsWith("W/") }
        if (strong != null) return strong == etag
        return meta.lastModified != null && meta.lastModified == lastModified
    }

    const val HTTP_PARTIAL = 206
    const val HTTP_RANGE_NOT_SATISFIABLE = 416
}
