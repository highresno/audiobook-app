package no.highres.audiobook.drive

/** Tells an image's real type from its first bytes, so Drive gets the right MIME type for a PNG or WebP cover. */
object ImageType {
    fun mimeOf(bytes: ByteArray): String = when {
        bytes.startsWith(0x89, 0x50, 0x4E, 0x47) -> "image/png"

        bytes.startsWith(0x52, 0x49, 0x46, 0x46) && bytes.size >= 12 &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte() -> "image/webp"

        bytes.startsWith(0x47, 0x49, 0x46) -> "image/gif"

        else -> "image/jpeg"
    }

    private fun ByteArray.startsWith(vararg head: Int): Boolean =
        size >= head.size && head.indices.all { this[it] == head[it].toByte() }
}
