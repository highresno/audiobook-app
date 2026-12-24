package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LibraryMergeTest {
    private fun book(id: String, key: String = "", position: Long = 0) = SnapshotBook(
        id = id,
        title = id,
        author = "A",
        durationMs = 1000,
        positionMs = position,
        speed = 1f,
        skipSilence = false,
        voiceBoost = false,
        status = "IN_PROGRESS",
        addedAt = 1,
        sourceKey = key,
        files = emptyList(),
        chapters = emptyList()
    )

    private fun podcast(id: String, feed: String = "https://x/$id") = SnapshotPodcast(
        id = id,
        feedUrl = feed,
        title = id
    )

    private fun snap(install: String?, vararg books: SnapshotBook, podcasts: List<SnapshotPodcast> = emptyList()) =
        LibrarySnapshot(savedAt = 1, books = books.toList(), podcasts = podcasts, installId = install)

    @Test
    fun ownFileOrNoFileIsReplaced() {
        val mine = snap("me", book("a"))
        assertSame(mine, LibraryMerge.merge(mine, null))
        assertSame(mine, LibraryMerge.merge(mine, snap("me", book("old"))))
    }

    @Test
    fun fileFromBeforeInstallsWereRecordedIsMergedAsAnotherPhones() {
        // An old phone on a build from before install ids: its books must not vanish from Drive.
        val mine = snap("me", book("a"))
        val merged = LibraryMerge.merge(mine, snap(null, book("a"), book("old")))
        assertEquals(listOf("a", "old"), merged.books.map { it.id })
    }

    @Test
    fun anotherPhonesExtraBooksAndPodcastsAreKept() {
        val mine = snap("new", book("a", position = 50), podcasts = listOf(podcast("p1")))
        val theirs = snap(
            "old",
            book("a", position = 10),
            book("b"),
            podcasts = listOf(podcast("p1"), podcast("p2"))
        )
        val merged = LibraryMerge.merge(mine, theirs)
        assertEquals(listOf("a", "b"), merged.books.map { it.id })
        assertEquals(50L, merged.books.first().positionMs)
        assertEquals(listOf("p1", "p2"), merged.podcasts.map { it.id })
        assertEquals("new", merged.installId)
    }

    @Test
    fun sameAudioUnderAnotherIdIsNotKeptTwice() {
        val mine = snap("new", book("a", key = "k1"))
        val theirs = snap("old", book("x", key = "k1"), book("bad/id"))
        assertEquals(listOf("a"), LibraryMerge.merge(mine, theirs).books.map { it.id })
    }

    @Test
    fun samePodcastFeedUnderAnotherIdIsNotKeptTwice() {
        val mine = snap("new", podcasts = listOf(podcast("p1", feed = "https://f")))
        val theirs = snap("old", podcasts = listOf(podcast("p9", feed = "https://f")))
        assertEquals(listOf("p1"), LibraryMerge.merge(mine, theirs).podcasts.map { it.id })
    }

    @Test
    fun booksAndPodcastsRemovedHereAreNotBroughtBack() {
        val removed = listOf(
            SnapshotRemoval(SnapshotRemoval.BOOK, "b", "kb", at = 1),
            SnapshotRemoval(SnapshotRemoval.BOOK, "gone-id", "k2", at = 1),
            SnapshotRemoval(SnapshotRemoval.PODCAST, "p2", "https://x/p2", at = 1)
        )
        val mine = snap("new", book("a")).copy(removed = removed)
        val theirs = snap(
            "old",
            book("b", key = "kb"),
            book("c", key = "k2"),
            book("d"),
            podcasts = listOf(podcast("p2"), podcast("p3"))
        )
        val merged = LibraryMerge.merge(mine, theirs)
        assertEquals(listOf("a", "d"), merged.books.map { it.id })
        assertEquals(listOf("p3"), merged.podcasts.map { it.id })
        assertEquals(removed, merged.removed)
    }

    @Test
    fun theOtherPhonesRemovalsAreKeptButNeverRemoveWhatThisPhoneHas() {
        val mine = snap("new", book("a"))
        val theirs = snap("old").copy(
            removed = listOf(
                SnapshotRemoval(SnapshotRemoval.BOOK, "a", at = 1),
                SnapshotRemoval(SnapshotRemoval.BOOK, "z", at = 1)
            )
        )
        val merged = LibraryMerge.merge(mine, theirs)
        assertEquals(listOf("a"), merged.books.map { it.id })
        assertEquals(listOf("z"), merged.removed.map { it.id })
    }

    @Test
    fun oldRemovalsAreForgotten() {
        val now = Removals.RETENTION_MS + 10
        val list = listOf(
            SnapshotRemoval(SnapshotRemoval.BOOK, "old", at = 5),
            SnapshotRemoval(SnapshotRemoval.BOOK, "recent", at = now - 1)
        )
        assertEquals(listOf("recent"), Removals.prune(list, now).map { it.id })
    }

    @Test
    fun restoreSkipsWhatTheFileSaysWasRemoved() {
        val s = snap("old", book("a"), book("b", key = "kb"), podcasts = listOf(podcast("p1"))).copy(
            removed = listOf(
                SnapshotRemoval(SnapshotRemoval.BOOK, "other", "kb", at = 1),
                SnapshotRemoval(SnapshotRemoval.PODCAST, "p1", at = 1)
            )
        )
        val live = LibrarySnapshotJson.live(s)
        assertEquals(listOf("a"), live.books.map { it.id })
        assertEquals(emptyList<String>(), live.podcasts.map { it.id })
    }

    @Test
    fun anUnreadableLibraryInDriveIsNeverOverwritten() {
        val mine = snap("me", book("a"))
        assertEquals(LibraryMerge.Plan.Unreadable, LibraryMerge.plan("{ not json", mine))
        assertEquals(LibraryMerge.Plan.Unreadable, LibraryMerge.plan("""{"version":1}""", mine))
        assertEquals(LibraryMerge.Plan.Unreadable, LibraryMerge.plan("", mine))
    }

    @Test
    fun aNewerLibraryIsLeftAloneAndAMissingOneIsWritten() {
        val mine = snap("me", book("a"))
        assertEquals(LibraryMerge.Plan.KeepNewer, LibraryMerge.plan("""{"version":99,"savedAt":1,"books":[]}""", mine))
        assertEquals(LibraryMerge.Plan.Write(mine), LibraryMerge.plan(null, mine))
    }

    @Test
    fun aReadableLibraryFromAnotherPhoneIsMerged() {
        val mine = snap("me", book("a"))
        val theirs = LibrarySnapshotJson.encode(snap("old", book("b")))
        val plan = LibraryMerge.plan(theirs, mine) as LibraryMerge.Plan.Write
        assertEquals(listOf("a", "b"), plan.snapshot.books.map { it.id })
    }

    @Test
    fun removalsSurviveARoundTripAndOldFilesStillRead() {
        val s = snap("me", book("a")).copy(removed = listOf(SnapshotRemoval(SnapshotRemoval.BOOK, "x", "k", at = 3)))
        assertEquals(s, LibrarySnapshotJson.decode(LibrarySnapshotJson.encode(s)))
        val old = """{"version":1,"savedAt":1,"books":[]}"""
        assertEquals(emptyList<SnapshotRemoval>(), LibrarySnapshotJson.decode(old)?.removed)
    }

    @Test
    fun whatOnlyTheOtherPhoneHeardInAPodcastIsKept() {
        fun heard(guid: String, at: Long) = SnapshotEpisode(guid = guid, audioUrl = "https://x/$guid", positionMs = at)
        val mine = snap("new", podcasts = listOf(podcast("p1").copy(episodes = listOf(heard("a", 50)))))
        val theirs =
            snap("old", podcasts = listOf(podcast("p1").copy(episodes = listOf(heard("a", 10), heard("b", 20)))))
        val merged = LibraryMerge.merge(mine, theirs).podcasts.single().episodes
        assertEquals(listOf("a" to 50L, "b" to 20L), merged.map { it.guid to it.positionMs })
    }
}
