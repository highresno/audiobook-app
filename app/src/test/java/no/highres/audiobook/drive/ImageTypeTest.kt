package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageTypeTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test
    fun tellsTypeFromFirstBytes() {
        assertEquals("image/png", ImageType.mimeOf(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A)))
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1)
        assertEquals("image/webp", ImageType.mimeOf(webp))
        assertEquals("image/jpeg", ImageType.mimeOf(bytes(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals("image/jpeg", ImageType.mimeOf(ByteArray(0)))
    }
}
