package no.highres.audiobook.drive

/**
 * Keeps library.json from losing what another phone wrote. When two installs back up to the same Drive folder
 * (typically the old and the new phone during a switch), each would otherwise replace the file with only its own
 * books. This is not sync: this phone's own entries always win, and the other phone's books and podcasts that this
 * phone doesn't have are kept as they were, unless this phone deleted or unsubscribed them on purpose.
 */
object LibraryMerge {
    /** What a backup should do with the library.json now in Drive. */
    sealed interface Plan {
        /** Written by a newer app version: left alone. */
        data object KeepNewer : Plan

        /** There, but can't be read: never replaced, the listener is told. */
        data object Unreadable : Plan

        data class Write(val snapshot: LibrarySnapshot) : Plan
    }

    /** Decides the backup from [current] (library.json's text in Drive, or null when there is none) and [mine]. */
    fun plan(current: String?, mine: LibrarySnapshot): Plan {
        if (current == null) return Plan.Write(mine)
        if (LibrarySnapshotJson.isNewer(current)) return Plan.KeepNewer
        val theirs = LibrarySnapshotJson.decode(current) ?: return Plan.Unreadable
        return Plan.Write(merge(mine, theirs))
    }

    /**
     * What to upload when [existing] is the library.json now in Drive and [mine] is this phone's snapshot.
     * A file this install wrote is simply replaced. One from before installs were recorded counts as another
     * phone's: an old phone still on an older build must not lose its books from Drive. (If it is this phone's own
     * older file, it holds nothing this phone hasn't kept or deliberately removed, so merging changes nothing.)
     */
    fun merge(mine: LibrarySnapshot, existing: LibrarySnapshot?): LibrarySnapshot {
        if (existing == null) return mine
        if (existing.installId != null && existing.installId == mine.installId) return mine
        val gone = Removals.Index(mine.removed)
        val ids = mine.books.map { it.id }.toSet()
        val keys = mine.books.map { it.sourceKey }.filter { it.isNotEmpty() }.toSet()
        val keptBooks = existing.books.filter { b ->
            LibrarySnapshotJson.isSafeId(b.id) &&
                b.id !in ids &&
                (b.sourceKey.isEmpty() || b.sourceKey !in keys) &&
                !gone.book(b.id, b.sourceKey)
        }
        val podcastIds = mine.podcasts.map { it.id }.toSet()
        val feeds = mine.podcasts.map { it.feedUrl }.toSet()
        val keptPodcasts = existing.podcasts.filter {
            it.id !in podcastIds && it.feedUrl !in feeds && !gone.podcast(it.id, it.feedUrl)
        }
        // The other phone's removals are kept too, except for what this phone has: its own entries win.
        val theirRemovals = existing.removed.filter { r ->
            when (r.kind) {
                SnapshotRemoval.BOOK -> r.id !in ids && (r.key.isEmpty() || r.key !in keys)
                SnapshotRemoval.PODCAST -> r.id !in podcastIds && r.key !in feeds
                else -> false
            }
        }
        return mine.copy(
            books = mine.books + keptBooks,
            podcasts = mine.podcasts.map { withTheirListening(it, existing) } + keptPodcasts,
            removed = Removals.prune(mine.removed + theirRemovals, mine.savedAt)
        )
    }

    /** This phone's podcast, with what only the other phone has listened to in it. For an episode in both, mine wins. */
    private fun withTheirListening(mine: SnapshotPodcast, existing: LibrarySnapshot): SnapshotPodcast {
        val theirs = existing.podcasts.firstOrNull { it.id == mine.id || it.feedUrl == mine.feedUrl } ?: return mine
        val known = mine.episodes.map { it.guid }.toSet()
        return mine.copy(episodes = mine.episodes + theirs.episodes.filter { it.guid !in known })
    }
}
