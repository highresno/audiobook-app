package no.highres.audiobook.drive

import java.io.File

/**
 * Books deleted and podcasts unsubscribed on this phone, kept in a small file and written into library.json for
 * [RETENTION_MS]. Without them, merging with another phone's library.json would bring them back.
 */
class Removals(private val file: File) {
    fun load(): List<SnapshotRemoval> = synchronized(LOCK) {
        if (!file.exists()) return emptyList()
        LibrarySnapshotJson.decodeRemovals(runCatching { file.readText() }.getOrDefault(""))
    }

    fun add(removal: SnapshotRemoval) = synchronized(LOCK) {
        save(prune(load().filterNot { it.kind == removal.kind && it.id == removal.id } + removal, removal.at))
    }

    /**
     * Reads, changes and writes the list in one step under the lock, so a removal added meanwhile (a delete while a
     * backup prunes old ones) is never written over. Returns the list as saved.
     */
    fun update(transform: (List<SnapshotRemoval>) -> List<SnapshotRemoval>): List<SnapshotRemoval> =
        synchronized(LOCK) {
            val before = load()
            val after = transform(before)
            if (after != before) save(after)
            after
        }

    private fun save(list: List<SnapshotRemoval>) {
        if (list.isEmpty()) {
            file.delete()
            return
        }
        AtomicText.write(file, LibrarySnapshotJson.encodeRemovals(list))
    }

    /** Looks up whether a book or podcast is named in a removal list, by id or by source key / feed address. */
    class Index(list: List<SnapshotRemoval>) {
        private val bookIds = list.filter { it.kind == SnapshotRemoval.BOOK }.map { it.id }.toSet()
        private val bookKeys = list.filter { it.kind == SnapshotRemoval.BOOK && it.key.isNotEmpty() }
            .map { it.key }.toSet()
        private val podcastIds = list.filter { it.kind == SnapshotRemoval.PODCAST }.map { it.id }.toSet()
        private val feeds = list.filter { it.kind == SnapshotRemoval.PODCAST && it.key.isNotEmpty() }
            .map { it.key }.toSet()

        fun book(id: String, sourceKey: String): Boolean =
            id in bookIds || (sourceKey.isNotEmpty() && sourceKey in bookKeys)

        fun podcast(id: String, feedUrl: String): Boolean = id in podcastIds || feedUrl in feeds
    }

    companion object {
        /** How long a removal is remembered: long enough for any phone switch. */
        const val RETENTION_MS = 180L * 24 * 60 * 60 * 1000

        private val LOCK = Any()

        fun prune(list: List<SnapshotRemoval>, now: Long): List<SnapshotRemoval> =
            list.filter { now - it.at < RETENTION_MS }.distinctBy { it.kind to it.id }

        fun of(filesDir: File) = Removals(File(filesDir, "drive/removed.json"))
    }
}
