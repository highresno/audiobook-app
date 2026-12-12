package no.highres.audiobook.importer

/** Which files and folders of a picked folder are taken in as a book's audio. */
object ImportFilter {
    /** AppleDouble files ("._01.mp3") are about 4 KB; no real audio file of a book is this small. */
    const val MIN_AUDIO_BYTES = 16L * 1024

    private val AUDIO_EXTENSIONS = setOf("m4b", "m4a", "mp4", "aac", "mp3", "ogg", "opus", "flac", "wav")

    fun hasAudioExtension(name: String) = name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

    /** Hidden files and folders (".Trashes", "._01.mp3", ".trashed-…") and Mac archive leftovers are skipped. */
    fun isHidden(name: String) = name.startsWith(".") || name == "__MACOSX"

    /**
     * True for a file that should become part of the book. [size] is 0 when the provider doesn't know it,
     * and such files are kept.
     */
    fun isBookAudio(name: String, size: Long): Boolean =
        !isHidden(name) && hasAudioExtension(name) && (size <= 0 || size >= MIN_AUDIO_BYTES)
}
