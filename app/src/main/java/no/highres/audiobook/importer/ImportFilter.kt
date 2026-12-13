package no.highres.audiobook.importer

/** Which files and folders of a picked folder are taken in as a book's audio. */
object ImportFilter {
    /** AppleDouble files ("._01.mp3") are about 4 KB; no real audio file of a book is this small. */
    const val MIN_AUDIO_BYTES = 16L * 1024

    private val AUDIO_EXTENSIONS = setOf("m4b", "m4a", "mp4", "aac", "mp3", "ogg", "opus", "flac", "wav")

    fun hasAudioExtension(name: String) = name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

    /**
     * The extension the copy on the phone gets: the name's own when it is a known audio one, else "mp3". A name
     * from the file provider can hold anything, and must never steer the copy out of the book's folder.
     */
    fun safeExtension(name: String): String =
        name.substringAfterLast('.', "").lowercase().takeIf { it in AUDIO_EXTENSIONS } ?: "mp3"

    /** Hidden files and folders (".Trashes", "._01.mp3", ".trashed-…") and Mac archive leftovers are skipped. */
    fun isHidden(name: String) = name.startsWith(".") || name == "__MACOSX"

    /**
     * True for a file that should become part of the book. [size] is 0 when the provider doesn't know it,
     * and such files are kept.
     */
    fun isBookAudio(name: String, size: Long): Boolean =
        !isHidden(name) && hasAudioExtension(name) && (size <= 0 || size >= MIN_AUDIO_BYTES)
}
