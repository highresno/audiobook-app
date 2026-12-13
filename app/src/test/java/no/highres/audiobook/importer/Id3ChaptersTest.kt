package no.highres.audiobook.importer

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class Id3ChaptersTest {
    private fun syncsafe(n: Int) = byteArrayOf(
        ((n shr 21) and 0x7F).toByte(),
        ((n shr 14) and 0x7F).toByte(),
        ((n shr 7) and 0x7F).toByte(),
        (n and 0x7F).toByte()
    )

    private fun int32(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())

    private fun frame(id: String, body: ByteArray, version: Int): ByteArray =
        id.toByteArray(Charsets.ISO_8859_1) +
            (if (version == 4) syncsafe(body.size) else int32(body.size)) +
            byteArrayOf(0, 0) + body

    private fun title(text: String, version: Int, encoding: Int = 3): ByteArray {
        val bytes = when (encoding) {
            1 -> text.toByteArray(Charsets.UTF_16)
            0 -> text.toByteArray(Charsets.ISO_8859_1)
            else -> text.toByteArray(Charsets.UTF_8)
        }
        return frame("TIT2", byteArrayOf(encoding.toByte()) + bytes, version)
    }

    private fun chap(id: String, startMs: Int, endMs: Int, sub: ByteArray, version: Int) = frame(
        "CHAP",
        id.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0) + int32(startMs) + int32(endMs) +
            int32(-1) + int32(-1) + sub,
        version
    )

    private fun tag(version: Int, frames: List<ByteArray>, padding: Int = 32): ByteArray {
        val body = ByteArrayOutputStream().apply {
            frames.forEach { write(it) }
            write(ByteArray(padding))
        }.toByteArray()
        return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + syncsafe(body.size) + body +
            ByteArray(100) { 0x55 } // Some "audio" after the tag.
    }

    @Test
    fun readsChaptersFromVersion3() {
        val v = 3
        val bytes = tag(
            v,
            listOf(
                frame("TIT2", byteArrayOf(3) + "The Book".toByteArray(), v),
                chap("ch1", 600_000, 1_200_000, title("Two", v), v),
                chap("ch0", 0, 600_000, title("Opening", v), v)
            )
        )
        val marks = Id3Chapters.read(ArrayByteSource(bytes))
        assertEquals(listOf(FileChapterMark("Opening", 0), FileChapterMark("Two", 600_000)), marks)
    }

    @Test
    fun readsVersion4WithUtf16AndUntitledChapters() {
        val v = 4
        val bytes = tag(
            v,
            listOf(
                chap("a", 0, 5_000, title("Kapittel én", v, encoding = 1), v),
                chap("b", 5_000, 9_000, ByteArray(0), v)
            )
        )
        val marks = Id3Chapters.read(ArrayByteSource(bytes))
        assertEquals(listOf(FileChapterMark("Kapittel én", 0), FileChapterMark("", 5_000)), marks)
    }

    @Test
    fun readsVersion4ChaptersAfterAFrameWithAPlainSize() {
        val v = 4
        // A cover frame of 300 bytes written with a plain 32-bit size, as older iTunes does in 2.4 tags.
        val picture = ByteArray(300) { 7 }
        val apic = "APIC".toByteArray(Charsets.ISO_8859_1) + int32(picture.size) + byteArrayOf(0, 0) + picture
        val bytes =
            tag(v, listOf(apic, chap("a", 0, 5_000, title("One", v), v), chap("b", 5_000, 9_000, title("Two", v), v)))
        val marks = Id3Chapters.read(ArrayByteSource(bytes))
        assertEquals(listOf(FileChapterMark("One", 0), FileChapterMark("Two", 5_000)), marks)
    }

    @Test
    fun noTagOrBrokenTagGivesNothing() {
        assertEquals(emptyList<FileChapterMark>(), Id3Chapters.read(ArrayByteSource(ByteArray(400) { 0x55 })))
        val cut = tag(3, listOf(chap("a", 0, 5_000, title("A", 3), 3))).copyOfRange(0, 20)
        assertEquals(emptyList<FileChapterMark>(), Id3Chapters.read(ArrayByteSource(cut)))
    }
}
