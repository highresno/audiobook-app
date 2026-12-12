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

    @Test
    fun movedFeeds() {
        val now = "https://old.example.com/feed"
        assertEquals("https://new.example.com/feed", PodcastIds.movedFeed(now, "https://new.example.com/feed"))
        assertNull(PodcastIds.movedFeed(now, now))
        assertNull(PodcastIds.movedFeed(now, null))
        assertNull(PodcastIds.movedFeed(now, "not a link"))
        assertNull(PodcastIds.movedFeed(now, "ftp://x.example.com/feed"))
    }

    @Test
    fun `feed key ignores the scheme, a trailing slash and the host's capitals`() {
        val key = PodcastIds.feedKey("https://Feeds.Example.com/show/rss/")
        assertEquals(key, PodcastIds.feedKey("http://feeds.example.com/show/rss"))
        assertEquals("feeds.example.com/show/RSS", PodcastIds.feedKey("https://feeds.example.com/show/RSS"))
    }
}
