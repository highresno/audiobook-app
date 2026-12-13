package no.highres.audiobook.drive

import java.io.File

/**
 * Books from library.json that this phone could not restore, because their audio never fully reached Drive.
 * Kept in a small file and written back into every backup, so a new phone never erases them from Drive.
 */
class CarriedBooks(private val file: File) {
    fun load(): List<SnapshotBook> = synchronized(LOCK) {
        if (file.exists()) {
            LibrarySnapshotJson.decodeBooks(runCatching { file.readText() }.getOrDefault(""))
        } else {
            emptyList()
        }
    }

    fun save(books: List<SnapshotBook>) = synchronized(LOCK) { write(books) }

    /** Reads, changes and writes in one step, so a restore that adds books meanwhile is never written over. */
    fun update(transform: (List<SnapshotBook>) -> List<SnapshotBook>): List<SnapshotBook> = synchronized(LOCK) {
        val before = load()
        val after = transform(before)
        if (after != before) write(after)
        after
    }

    private fun write(books: List<SnapshotBook>) {
        if (books.isEmpty()) {
            file.delete()
            return
        }
        AtomicText.write(file, LibrarySnapshotJson.encodeBooks(books))
    }

    private companion object {
        val LOCK = Any()
    }
}
