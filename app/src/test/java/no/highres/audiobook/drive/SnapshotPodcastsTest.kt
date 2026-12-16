package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotPodcastsTest {
    @Test
    fun olderLibraryFilesHaveNoPodcasts() {
        val old = """{"version":1,"savedAt":5,"books":[]}"""
        assertEquals(emptyList<SnapshotPodcast>(), LibrarySnapshotJson.decode(old)!!.podcasts)
    }

    @Test
    fun podcastsRoundTrip() {
        val p = SnapshotPodcast(
            id = "pod_1",
            feedUrl = "https://example.com/rss",
            title = "Show",
            customTitle = "My show",
            customImageDriveId = "drive-1",
            speed = 1.5f,
            introSkipSec = 30,
            outroSkipSec = 60,
            sortOrder = 3,
            favourites = listOf(SnapshotFavourite(guid = "g1", audioUrl = "https://example.com/1.mp3", at = 9))
        )
        val text = LibrarySnapshotJson.encode(LibrarySnapshot(savedAt = 1, books = emptyList(), podcasts = listOf(p)))
        assertEquals(listOf(p), LibrarySnapshotJson.decode(text)!!.podcasts)
    }

    @Test
    fun olderPodcastEntriesHaveNoOrderOrFavourites() {
        val old = """{"version":1,"savedAt":5,"books":[],"podcasts":[{"id":"pod_1","feedUrl":"u","title":"T"}]}"""
        val p = LibrarySnapshotJson.decode(old)!!.podcasts.single()
        assertEquals(0, p.sortOrder)
        assertEquals(emptyList<SnapshotFavourite>(), p.favourites)
    }
}
