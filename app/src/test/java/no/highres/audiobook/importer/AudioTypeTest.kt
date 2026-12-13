package no.highres.audiobook.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioTypeTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    private fun text(s: String, pad: Int = 0) = ByteArray(pad) + s.toByteArray(Charsets.US_ASCII)

    @Test
    fun mp4BrandsAreTold() {
        assertEquals("m4b", AudioType.sniff(text("ftypM4B ", pad = 4)))
        assertEquals("m4a", AudioType.sniff(text("ftypM4A ", pad = 4)))
        assertEquals("m4a", AudioType.sniff(text("ftypisom", pad = 4)))
    }

    @Test
    fun mp3WithTagOrFrameSync() {
        assertEquals("mp3", AudioType.sniff(text("ID3\u0004")))
        assertEquals("mp3", AudioType.sniff(bytes(0xFF, 0xFB, 0x90, 0x00)))
        assertEquals("aac", AudioType.sniff(bytes(0xFF, 0xF1, 0x50, 0x80)))
    }

    @Test
    fun otherContainersAndUnknown() {
        assertEquals("ogg", AudioType.sniff(text("OggS")))
        assertEquals("flac", AudioType.sniff(text("fLaC")))
        assertEquals("wav", AudioType.sniff(text("RIFF\u0000\u0000\u0000\u0000WAVE")))
        assertNull(AudioType.sniff(text("<html>")))
        assertNull(AudioType.sniff(ByteArray(0)))
    }

    @Test
    fun nameKeepsItsExtensionOrGetsOne() {
        assertEquals("Book.m4b", AudioType.named("Book.m4b", text("ID3"), "audio/mpeg"))
        assertEquals("Book.m4b", AudioType.named("Book", text("ftypM4B ", pad = 4), null))
        assertEquals("audio.mp3", AudioType.named("audio", null, "audio/mpeg"))
        assertEquals("Book.m4a", AudioType.named("Book", text("????"), "audio/mp4; codecs=mp4a"))
        assertEquals("notes", AudioType.named("notes", text("hello"), "text/plain"))
    }
}
