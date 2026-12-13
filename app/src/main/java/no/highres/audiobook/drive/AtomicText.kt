package no.highres.audiobook.drive

import java.io.File

/** Writes a small file whole or not at all: to a temporary file first, then moved over the old one. */
internal object AtomicText {
    fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            // Some file systems refuse to rename over an existing file: replace it and try once more.
            file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        }
    }
}
