package no.highres.audiobook.importer

/**
 * Reads chapter marks from an MP3's ID3v2 tag (the ID3v2 Chapter Frame Addendum: `CHAP` frames, each with a start
 * time and usually a `TIT2` title). Versions 2.3 and 2.4 are read. Returns an empty list when the file has no tag,
 * no chapters, or a tag this reader doesn't understand.
 */
object Id3Chapters {
    /** A tag bigger than this is skipped rather than read into memory (covers make tags a few MB at most). */
    private const val MAX_TAG_BYTES = 32 * 1024 * 1024
    private const val HEADER = 10
    private const val FLAG_UNSYNC = 0x80
    private const val FLAG_EXTENDED = 0x40
    private const val FRAME_FLAG_UNSYNC = 0x0002
    private const val FRAME_FLAG_DATA_LENGTH = 0x0001

    fun read(src: ByteSource): List<FileChapterMark> = try {
        readOrThrow(src)
    } catch (_: Exception) {
        emptyList()
    }

    private fun readOrThrow(src: ByteSource): List<FileChapterMark> {
        if (src.size < HEADER) return emptyList()
        val head = src.readFully(0, HEADER)
        if (head[0] != 'I'.code.toByte() || head[1] != 'D'.code.toByte() || head[2] != '3'.code.toByte()) {
            return emptyList()
        }
        val version = head[3].toInt()
        if (version != 3 && version != 4) return emptyList()
        val flags = head[5].toInt() and 0xFF
        val size = syncsafe(head, 6)
        if (size <= 0 || size > MAX_TAG_BYTES || HEADER + size > src.size) return emptyList()
        var tag = src.readFully(HEADER.toLong(), size)
        // Version 2.3 unsynchronises the whole tag; 2.4 does it per frame.
        if (version == 3 && flags and FLAG_UNSYNC != 0) tag = resync(tag)
        var pos = 0
        if (flags and FLAG_EXTENDED != 0) {
            pos = if (version == 4) syncsafe(tag, 0) else 4 + int32(tag, 0)
        }
        return frames(tag, pos, tag.size, version)
            .filter { it.id == "CHAP" }
            .mapNotNull { chapter(it.body, version) }
            .sortedBy { it.startMs }
    }

    private class Frame(val id: String, val body: ByteArray)

    private fun frames(tag: ByteArray, from: Int, to: Int, version: Int): List<Frame> {
        val out = mutableListOf<Frame>()
        var pos = from
        while (pos + HEADER <= to) {
            val first = tag[pos].toInt()
            if (first == 0) break // Padding.
            val id = String(tag, pos, 4, Charsets.ISO_8859_1)
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
            val size = if (version == 4) v24Size(tag, pos, to) else int32(tag, pos + 4)
            val frameFlags = ((tag[pos + 8].toInt() and 0xFF) shl 8) or (tag[pos + 9].toInt() and 0xFF)
            val start = pos + HEADER
            if (size < 0 || start + size > to) break
            var body = tag.copyOfRange(start, start + size)
            if (version == 4) {
                if (frameFlags and FRAME_FLAG_DATA_LENGTH != 0 && body.size >= 4) body = body.copyOfRange(4, body.size)
                if (frameFlags and FRAME_FLAG_UNSYNC != 0) body = resync(body)
            }
            out += Frame(id, body)
            pos = start + size
        }
        return out
    }

    /**
     * A 2.4 frame size is meant to be syncsafe, but common taggers (older iTunes among them) write a plain 32-bit
     * number. The syncsafe reading is kept when it lands on the next frame, padding or the end; otherwise the
     * plain one is tried, as TagLib and mutagen do. Without this, one cover frame stopped the reader before the
     * chapters.
     */
    private fun v24Size(tag: ByteArray, pos: Int, to: Int): Int {
        val safe = syncsafe(tag, pos + 4)
        if (landsWell(tag, pos + HEADER + safe, to)) return safe
        val plain = int32(tag, pos + 4)
        return if (plain >= 0 && landsWell(tag, pos + HEADER + plain, to)) plain else safe
    }

    private fun landsWell(tag: ByteArray, next: Int, to: Int): Boolean = when {
        next < 0 || next > to -> false
        next == to || tag[next].toInt() == 0 -> true
        next + 4 > to -> false
        else -> String(tag, next, 4, Charsets.ISO_8859_1).all { it in 'A'..'Z' || it in '0'..'9' }
    }

    /** A CHAP frame: element id, start and end time in ms, two byte offsets, then frames such as TIT2. */
    private fun chapter(body: ByteArray, version: Int): FileChapterMark? {
        val idEnd = body.firstZero()
        if (idEnd < 0 || idEnd + 1 + 16 > body.size) return null
        val timesAt = idEnd + 1
        val startMs = int32(body, timesAt).toLong() and 0xFFFFFFFFL
        val subFrames = frames(body, timesAt + 16, body.size, version)
        val title = subFrames.firstOrNull { it.id == "TIT2" }?.let { text(it.body) }.orEmpty()
        return FileChapterMark(title.trim(), startMs)
    }

    /** A text frame's first string, in the encoding its first byte names. */
    internal fun text(body: ByteArray): String {
        if (body.isEmpty()) return ""
        val data = body.copyOfRange(1, body.size)
        val s = when (body[0].toInt()) {
            0 -> String(data, Charsets.ISO_8859_1)
            1 -> String(data, Charsets.UTF_16)
            2 -> String(data, Charsets.UTF_16BE)
            else -> String(data, Charsets.UTF_8)
        }
        return s.substringBefore('\u0000')
    }

    private fun ByteArray.firstZero(): Int {
        for (i in indices) if (this[i] == 0.toByte()) return i
        return -1
    }

    private fun syncsafe(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0x7F) shl 21) or ((b[at + 1].toInt() and 0x7F) shl 14) or
            ((b[at + 2].toInt() and 0x7F) shl 7) or (b[at + 3].toInt() and 0x7F)

    private fun int32(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    /** Undoes unsynchronisation: every 0xFF 0x00 pair was written for a plain 0xFF. */
    private fun resync(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            out.write(b[i].toInt())
            if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1] == 0.toByte()) i++
            i++
        }
        return out.toByteArray()
    }
}
