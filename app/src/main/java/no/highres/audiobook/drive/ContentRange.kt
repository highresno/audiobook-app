package no.highres.audiobook.drive

/** Helpers for Drive's resumable upload protocol. */
object ContentRange {
    /** Header for one chunk: `bytes 0-8388607/52428800`. */
    fun chunk(from: Long, length: Long, total: Long): String = "bytes $from-${from + length - 1}/$total"

    /** Header that asks where an interrupted upload stands: `bytes *\/52428800`. */
    fun status(total: Long): String = "bytes */$total"

    /**
     * Next byte to send, from a 308 response's `Range: bytes=0-1234` header. No header means nothing was stored.
     */
    fun nextOffset(rangeHeader: String?): Long {
        val end = rangeHeader?.substringAfterLast('-')?.trim()?.toLongOrNull() ?: return 0L
        return end + 1
    }
}
