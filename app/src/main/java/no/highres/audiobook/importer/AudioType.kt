package no.highres.audiobook.importer

/**
 * Works out an audio file's type when its name says nothing (a single file picked from a provider that gives a
 * name without ".m4b" or ".mp3"). The extension matters: it decides which chapter reader runs and the type the
 * file gets in Drive.
 */
object AudioType {
    /** The extension for what the file's first bytes look like, or null when they match no audio this app reads. */
    fun sniff(head: ByteArray): String? {
        fun ascii(from: Int, text: String) =
            head.size >= from + text.length && text.indices.all { head[from + it] == text[it].code.toByte() }
        return when {
            ascii(4, "ftyp") -> if (ascii(8, "M4B")) "m4b" else "m4a"

            ascii(0, "ID3") -> "mp3"

            ascii(0, "OggS") -> "ogg"

            ascii(0, "fLaC") -> "flac"

            ascii(0, "RIFF") && ascii(8, "WAVE") -> "wav"

            head.size >= 2 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0 ->
                // MPEG audio frame sync. Layer bits 00 are ADTS AAC, anything else is MP3.
                if (head[1].toInt() and 0x06 == 0) "aac" else "mp3"

            else -> null
        }
    }

    /** The extension for a provider's MIME type, or null when it isn't one this app reads. */
    fun extensionForMime(mime: String?): String? = when (mime?.lowercase()?.substringBefore(';')?.trim()) {
        "audio/x-m4b", "audio/m4b" -> "m4b"
        "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/mp4a-latm" -> "m4a"
        "audio/mpeg", "audio/mp3", "audio/x-mp3", "audio/mpeg3" -> "mp3"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
        "audio/aac", "audio/aacp" -> "aac"
        else -> null
    }

    /** [name] with an audio extension: unchanged when it has one, else the sniffed or MIME one added. */
    fun named(name: String, head: ByteArray?, mime: String?): String {
        if (ImportFilter.hasAudioExtension(name)) return name
        val ext = head?.let { sniff(it) } ?: extensionForMime(mime) ?: return name
        return "$name.$ext"
    }
}
