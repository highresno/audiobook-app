package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Test

class EpisodeMatchTest {
    private fun item(guid: String, url: String) = FeedItem(guid, guid, 0, url, null, 0, 0, null)

    @Test
    fun matchesByGuidFirst() {
        val id = PodcastIds.episodeId("p", "g1")
        val stored = listOf(EpisodeMatch.Stored(id, "https://a/1.mp3"))
        val items = listOf(item("g1", "https://a/1.mp3"), item("g2", "https://a/2.mp3"))
        assertEquals(listOf(id, null), EpisodeMatch.match("p", items, stored))
    }

    @Test
    fun rewrittenGuidStillMatchesBySameAudio() {
        val stored = listOf(EpisodeMatch.Stored("old-1", "http://host.com/show/1.mp3?track=abc"))
        val items = listOf(item("new-guid", "https://HOST.com/show/1.mp3?track=xyz"))
        assertEquals(listOf("old-1"), EpisodeMatch.match("p", items, stored))
    }

    @Test
    fun addressMatchNeverTakesARowOwnedByGuid() {
        val owned = PodcastIds.episodeId("p", "g1")
        val stored = listOf(EpisodeMatch.Stored(owned, "https://a/same.mp3"))
        val items = listOf(item("other", "https://a/same.mp3"), item("g1", "https://a/same.mp3"))
        assertEquals(listOf(null, owned), EpisodeMatch.match("p", items, stored))
    }

    @Test
    fun addressKeyDropsSchemeQueryAndCase() {
        assertEquals("host/a.mp3", EpisodeMatch.addressKey("HTTPS://Host/a.mp3?x=1#t"))
    }
}
