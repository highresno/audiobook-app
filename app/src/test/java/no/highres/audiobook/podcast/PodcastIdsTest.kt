package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastIdsTest {
    @Test
    fun pastedLinks() {
        assertEquals("https://example.com/feed.xml", PodcastIds.normaliseUrl("  https://example.com/feed.xml "))
        assertEquals("http://example.com/rss", PodcastIds.normaliseUrl("http://example.com/rss"))
        assertEquals("https://example.com/rss", PodcastIds.normaliseUrl("feed://example.com/rss"))
        assertEquals("https://example.com/rss", PodcastIds.normaliseUrl("itpc://example.com/rss"))
        assertEquals("https://example.com/rss", PodcastIds.normaliseUrl("feed:https://example.com/rss"))
        assertEquals("https://example.com/rss", PodcastIds.normaliseUrl("example.com/rss"))
        assertNull(PodcastIds.normaliseUrl(""))
        assertNull(PodcastIds.normaliseUrl("not a link"))
        assertNull(PodcastIds.normaliseUrl("ftp://example.com/rss"))
        assertNull(PodcastIds.normaliseUrl("localhost"))
    }

    @Test
    fun stableIds() {
        val p = PodcastIds.podcastId("https://example.com/rss")
        assertEquals(p, PodcastIds.podcastId(" https://example.com/rss "))
        assertNotEquals(p, PodcastIds.podcastId("https://example.com/other"))
        val e = PodcastIds.episodeId(p, "guid-1")
        assertTrue(e.startsWith(PodcastIds.EPISODE_PREFIX))
        assertEquals(e, PodcastIds.episodeId(p, "guid-1"))
        assertNotEquals(e, PodcastIds.episodeId(p, "guid-2"))
    }
}
