package no.highres.audiobook.importer

import java.io.RandomAccessFile

/** Random-access bytes. Lets the parser run on files and on byte arrays in tests. */
interface ByteSource {
    val size: Long

    fun readFully(pos: Long, len: Int): ByteArray
}

class FileByteSource(private val file: RandomAccessFile) : ByteSource {
    override val size: Long get() = file.length()

    override fun readFully(pos: Long, len: Int): ByteArray {
        val buf = ByteArray(len)
        file.seek(pos)
        file.readFully(buf)
        return buf
    }
}

class ArrayByteSource(private val bytes: ByteArray) : ByteSource {
    override val size: Long get() = bytes.size.toLong()

    override fun readFully(pos: Long, len: Int): ByteArray = bytes.copyOfRange(pos.toInt(), pos.toInt() + len)
}

/**
 * Reads chapter marks from an M4B/MP4 file. Supports Nero chapters (`moov/udta/chpl`) and QuickTime chapter
 * tracks (`tref/chap` pointing at a text track). Returns an empty list when the file has none or is malformed.
 */
object Mp4Chapters {
    private data class Box(val type: String, val start: Long, val headerSize: Int, val end: Long) {
        val body: Long get() = start + headerSize
    }

    fun read(src: ByteSource): List<FileChapterMark> = try {
        val moov = children(src, 0, src.size).firstOrNull { it.type == "moov" }
        if (moov == null) {
            emptyList()
        } else {
            val quickTime = readQuickTime(src, moov)
            quickTime.ifEmpty { readNero(src, moov) }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun children(src: ByteSource, from: Long, to: Long): List<Box> {
        val out = mutableListOf<Box>()
        var pos = from
        while (pos + 8 <= to) {
            val h = src.readFully(pos, 8)
            var size = u32(h, 0)
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) {
                size = u64(src.readFully(pos + 8, 8), 0)
                header = 16
            } else if (size == 0L) {
                size = to - pos
            }
            if (size < header) break
            val end = (pos + size).coerceAtMost(to)
            out += Box(type, pos, header, end)
            pos += size
        }
        return out
    }

    private fun child(src: ByteSource, parent: Box, type: String): Box? =
        children(src, parent.body, parent.end).firstOrNull { it.type == type }

    private fun path(src: ByteSource, parent: Box, vararg types: String): Box? {
        var cur: Box = parent
        for (t in types) cur = child(src, cur, t) ?: return null
        return cur
    }

    private fun body(src: ByteSource, box: Box): ByteArray = src.readFully(box.body, (box.end - box.body).toInt())

    // Nero: version(1) flags(3) [reserved(4) if version 1] count(1) { start(8, 100 ns) len(1) title }
    private fun readNero(src: ByteSource, moov: Box): List<FileChapterMark> {
        val chpl = path(src, moov, "udta", "chpl") ?: return emptyList()
        val b = body(src, chpl)
        var p = 4
        if (b[0].toInt() != 0) p += 4
        val count = b[p].toInt() and 0xFF
        p += 1
        val out = mutableListOf<FileChapterMark>()
        repeat(count) {
            val start = u64(b, p)
            val len = b[p + 8].toInt() and 0xFF
            val title = String(b, p + 9, len, Charsets.UTF_8)
            out += FileChapterMark(title.trim(), start / 10_000)
            p += 9 + len
        }
        return out
    }

    private fun readQuickTime(src: ByteSource, moov: Box): List<FileChapterMark> {
        val traks = children(src, moov.body, moov.end).filter { it.type == "trak" }
        val chapterIds = traks.mapNotNull { path(src, it, "tref", "chap") }
            .flatMap { chap ->
                val b = body(src, chap)
                (0 until b.size / 4).map { u32(b, it * 4) }
            }
            .toSet()
        if (chapterIds.isEmpty()) return emptyList()
        val trak = traks.firstOrNull { t ->
            val tkhd = child(src, t, "tkhd") ?: return@firstOrNull false
            val b = body(src, tkhd)
            val id = if (b[0].toInt() == 1) u32(b, 20) else u32(b, 12)
            id in chapterIds
        } ?: return emptyList()

        val mdhd = path(src, trak, "mdia", "mdhd") ?: return emptyList()
        val mb = body(src, mdhd)
        val timescale = if (mb[0].toInt() == 1) u32(mb, 20) else u32(mb, 12)
        if (timescale <= 0) return emptyList()
        val stbl = path(src, trak, "mdia", "minf", "stbl") ?: return emptyList()

        val durations = child(src, stbl, "stts")?.let { box ->
            val b = body(src, box)
            val n = u32(b, 4).toInt()
            (0 until n).flatMap { i -> List(u32(b, 8 + i * 8).toInt()) { u32(b, 12 + i * 8) } }
        } ?: return emptyList()
        val sizes = child(src, stbl, "stsz")?.let { box ->
            val b = body(src, box)
            val fixed = u32(b, 4)
            val n = u32(b, 8).toInt()
            if (fixed != 0L) List(n) { fixed } else List(n) { u32(b, 12 + it * 4) }
        } ?: return emptyList()
        val chunkOffsets = (child(src, stbl, "stco") ?: child(src, stbl, "co64"))?.let { box ->
            val b = body(src, box)
            val n = u32(b, 4).toInt()
            if (box.type == "stco") List(n) { u32(b, 8 + it * 4) } else List(n) { u64(b, 8 + it * 8) }
        } ?: return emptyList()
        val stsc = child(src, stbl, "stsc")?.let { box ->
            val b = body(src, box)
            val n = u32(b, 4).toInt()
            List(n) { u32(b, 8 + it * 12).toInt() to u32(b, 12 + it * 12).toInt() }
        } ?: return emptyList()

        val sampleOffsets = mutableListOf<Long>()
        var sample = 0
        for (chunk in chunkOffsets.indices) {
            val entry = stsc.lastOrNull { it.first <= chunk + 1 } ?: break
            var off = chunkOffsets[chunk]
            repeat(entry.second) {
                if (sample < sizes.size) {
                    sampleOffsets += off
                    off += sizes[sample]
                    sample++
                }
            }
        }

        val out = mutableListOf<FileChapterMark>()
        var t = 0L
        for (i in sampleOffsets.indices) {
            if (i >= durations.size) break
            val size = sizes[i].toInt()
            val title = if (size >= 2) {
                val b = src.readFully(sampleOffsets[i], size)
                val len = ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
                textSample(b, 2, len.coerceAtMost(size - 2))
            } else {
                ""
            }
            out += FileChapterMark(title.trim(), t * 1000 / timescale)
            t += durations[i]
        }
        return out
    }

    private fun u32(b: ByteArray, p: Int): Long =
        ((b[p].toLong() and 0xFF) shl 24) or ((b[p + 1].toLong() and 0xFF) shl 16) or
            ((b[p + 2].toLong() and 0xFF) shl 8) or (b[p + 3].toLong() and 0xFF)

    private fun u64(b: ByteArray, p: Int): Long = (u32(b, p) shl 32) or u32(b, p + 4)

    /** QuickTime text samples are UTF-8, or UTF-16 when they start with a byte order mark. */
    internal fun textSample(b: ByteArray, offset: Int, length: Int): String {
        if (length >= 2) {
            val b0 = b[offset].toInt() and 0xFF
            val b1 = b[offset + 1].toInt() and 0xFF
            if (b0 == 0xFE && b1 == 0xFF) return String(b, offset + 2, length - 2, Charsets.UTF_16BE)
            if (b0 == 0xFF && b1 == 0xFE) return String(b, offset + 2, length - 2, Charsets.UTF_16LE)
        }
        return String(b, offset, length, Charsets.UTF_8)
    }
}
