package no.highres.audiobook.drive

import java.io.File

/**
 * Books from library.json that this phone could not restore, because their audio never fully reached Drive.
 * Kept in a small file and written back into every backup, so a new phone never erases them from Drive.
 */
class CarriedBooks(private val file: File) {
    fun load(): List<SnapshotBook> =
        if (file.exists()) {
            LibrarySnapshotJson.decodeBooks(
                runCatching {
                    file.readText()
                }.getOrDefault("")
            )
        } else {
            emptyList()
        }

    fun save(books: List<SnapshotBook>) {
        if (books.isEmpty()) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(LibrarySnapshotJson.encodeBooks(books))
        tmp.renameTo(file)
    }
}
