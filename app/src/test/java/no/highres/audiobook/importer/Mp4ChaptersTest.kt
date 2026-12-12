package no.highres.audiobook.importer

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

class Mp4ChaptersTest {
    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val body = parts.fold(ByteArray(0)) { a, b -> a + b }
        return ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(type.toByteArray()).put(body).array()
    }

    private fun ints(vararg v: Int): ByteArray = ByteBuffer.allocate(v.size * 4).apply {
        v.forEach { putInt(it) }
    }.array()

    @Test
    fun readsNeroChapters() {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(1, 0, 0, 0))
        out.write(ints(0))
        out.write(2)
        listOf(0L to "Intro", 600_000_000L to "Chapter 1").forEach { (t, title) ->
            out.write(ByteBuffer.allocate(8).putLong(t).array())
            out.write(title.length)
            out.write(title.toByteArray())
        }
        val file = box("ftyp", "M4B ".toByteArray()) + box("moov", box("udta", box("chpl", out.toByteArray())))
        assertEquals(
            listOf(FileChapterMark("Intro", 0), FileChapterMark("Chapter 1", 60_000)),
            Mp4Chapters.read(ArrayByteSource(file))
        )
    }

    @Test
    fun readsQuickTimeChapterTrack() {
        fun sample(
            s: String
        ) = ByteBuffer.allocate(2 + s.length).putShort(s.length.toShort()).put(s.toByteArray()).array()
        val samples = sample("One") + sample("Two")
        val mdat = box("mdat", samples)
        val ftyp = box("ftyp", "M4B ".toByteArray())

        fun moov(dataStart: Int): ByteArray {
            val audio =
                box("trak", box("tkhd", ByteArray(12), ints(1), ByteArray(64)), box("tref", box("chap", ints(2))))
            val stbl = box(
                "stbl",
                box("stts", ints(0, 2, 1, 1000, 1, 2000)),
                box("stsz", ints(0, 0, 2, 5, 5)),
                box("stsc", ints(0, 1, 1, 2, 1)),
                box("stco", ints(0, 1, dataStart))
            )
            val text = box(
                "trak",
                box("tkhd", ByteArray(12), ints(2), ByteArray(64)),
                box("mdia", box("mdhd", ByteArray(12), ints(1000), ByteArray(8)), box("minf", stbl))
            )
            return box("moov", audio, text)
        }
        val probe = moov(0)
        val dataStart = ftyp.size + probe.size + 8
        val file = ftyp + moov(dataStart) + mdat
        assertEquals(
            listOf(FileChapterMark("One", 0), FileChapterMark("Two", 1000)),
            Mp4Chapters.read(ArrayByteSource(file))
        )
    }

    @Test
    fun emptyForGarbage() {
        assertEquals(emptyList<FileChapterMark>(), Mp4Chapters.read(ArrayByteSource(ByteArray(3))))
    }

    @Test
    fun quickTimeTitlesInUtf16WithByteOrderMark() {
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "Kapittel \u00f8".toByteArray(Charsets.UTF_16BE)
        assertEquals("Kapittel \u00f8", Mp4Chapters.textSample(be, 0, be.size))
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "\u00c5pning".toByteArray(Charsets.UTF_16LE)
        assertEquals("\u00c5pning", Mp4Chapters.textSample(le, 0, le.size))
        val utf8 = "Del \u00e6".toByteArray()
        assertEquals("Del \u00e6", Mp4Chapters.textSample(utf8, 0, utf8.size))
    }
}
