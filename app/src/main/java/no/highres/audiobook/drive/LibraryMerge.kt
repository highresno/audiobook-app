package no.highres.audiobook.drive

/**
 * Keeps library.json from losing what another phone wrote. When two installs back up to the same Drive folder
 * (typically the old and the new phone during a switch), each would otherwise replace the file with only its own
 * books. This is not sync: this phone's own entries always win, and the other phone's books and podcasts that this
 * phone doesn't have are kept as they were.
 */
object LibraryMerge {
    /**
     * What to upload when [existing] is the library.json now in Drive and [mine] is this phone's snapshot.
     * A file this install wrote, or one from before installs were recorded, is simply replaced.
     */
    fun merge(mine: LibrarySnapshot, existing: LibrarySnapshot?): LibrarySnapshot {
        if (existing == null) return mine
        val theirId = existing.installId
        if (theirId == null || theirId == mine.installId) return mine
        val ids = mine.books.map { it.id }.toSet()
        val keys = mine.books.map { it.sourceKey }.filter { it.isNotEmpty() }.toSet()
        val keptBooks = existing.books.filter { b ->
            LibrarySnapshotJson.isSafeId(b.id) && b.id !in ids && (b.sourceKey.isEmpty() || b.sourceKey !in keys)
        }
        val podcastIds = mine.podcasts.map { it.id }.toSet()
        val feeds = mine.podcasts.map { it.feedUrl }.toSet()
        val keptPodcasts = existing.podcasts.filter { it.id !in podcastIds && it.feedUrl !in feeds }
        return mine.copy(books = mine.books + keptBooks, podcasts = mine.podcasts + keptPodcasts)
    }
}
