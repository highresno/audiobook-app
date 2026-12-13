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
    fun fileFromBeforeInstallsWereRecordedIsReplaced() {
        val mine = snap("me", book("a"))
        assertSame(mine, LibraryMerge.merge(mine, snap(null, book("old"))))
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
}
