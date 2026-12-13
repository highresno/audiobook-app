package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PartialDownloadTest {
    private val url = "https://cdn.example/ep1.mp3"
    private val meta = PartMeta(url, etag = "\"abc\"", lastModified = null, total = 1_000)

    @Test
    fun metaSurvivesARoundTrip() {
        assertEquals(meta, PartMeta.decode(meta.encode()))
        assertEquals(PartMeta(url), PartMeta.decode(PartMeta(url).encode()))
        assertNull(PartMeta.decode("garbage"))
    }

    @Test
    fun resumeOnlyWhenTheServerCanProveItIsTheSameFile() {
        assertEquals(
            mapOf("Range" to "bytes=400-", "If-Range" to "\"abc\""),
            PartialDownload.resumeHeaders(meta, url, 400)
        )
        // Nothing on the phone yet, no notes, a moved address, or nothing to prove the version: start over.
        assertNull(PartialDownload.resumeHeaders(meta, url, 0))
        assertNull(PartialDownload.resumeHeaders(null, url, 400))
        assertNull(PartialDownload.resumeHeaders(meta, "https://cdn.example/ep1.mp3?ad=2", 400))
        assertNull(PartialDownload.resumeHeaders(PartMeta(url), url, 400))
        // A weak ETag can't be used for If-Range; the date can.
        val weak = PartMeta(url, etag = "W/\"x\"", lastModified = "Sat, 12 Dec 2026 10:00:00 GMT")
        assertEquals("Sat, 12 Dec 2026 10:00:00 GMT", PartialDownload.resumeHeaders(weak, url, 1)!!["If-Range"])
    }

    @Test
    fun aPartialAnswerMustStartWhereTheFileStops() {
        assertEquals(PartOutcome.APPEND, PartialDownload.outcome(206, true, 400, meta, "bytes 400-999/1000"))
        assertEquals(PartOutcome.RESTART, PartialDownload.outcome(206, true, 400, meta, "bytes 0-999/1000"))
        // The file on the server changed size: the bytes after 400 belong to another version.
        assertEquals(PartOutcome.RESTART, PartialDownload.outcome(206, true, 400, meta, "bytes 400-1199/1200"))
        assertEquals(PartOutcome.RESTART, PartialDownload.outcome(206, true, 400, meta, null))
        assertEquals(PartOutcome.RESTART, PartialDownload.outcome(206, false, 0, null, "bytes 0-9/10"))
    }

    @Test
    fun aFullAnswerReplacesThePart() {
        assertEquals(PartOutcome.REPLACE, PartialDownload.outcome(200, true, 400, meta, null))
        assertEquals(PartOutcome.REPLACE, PartialDownload.outcome(200, false, 0, null, null))
        assertNull(PartialDownload.outcome(404, false, 0, null, null))
    }

    @Test
    fun rangeNotSatisfiableIsOnlyCompleteWhenTheSizesAgree() {
        assertEquals(PartOutcome.COMPLETE, PartialDownload.outcome(416, true, 1_000, meta, null))
        assertEquals(PartOutcome.RESTART, PartialDownload.outcome(416, true, 900, meta, null))
        assertEquals(PartOutcome.RESTART, PartialDownload.outcome(416, true, 900, PartMeta(url, etag = "\"a\""), null))
        // Checking a body that came without a length: nothing follows, so it was all there.
        assertEquals(
            PartOutcome.COMPLETE,
            PartialDownload.outcome(416, true, 900, PartMeta(url, etag = "\"a\""), null, verifying = true)
        )
    }

    @Test
    fun contentRangeIsRead() {
        assertEquals(100L to 1000L, PartialDownload.contentRange("bytes 100-199/1000"))
        assertEquals(100L to null, PartialDownload.contentRange("bytes 100-199/*"))
        assertNull(PartialDownload.contentRange("items 1-2/3"))
    }
}
