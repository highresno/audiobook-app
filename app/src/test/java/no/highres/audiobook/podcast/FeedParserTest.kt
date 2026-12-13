package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedParserTest {
    private val feed = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"
             xmlns:content="http://purl.org/rss/1.0/modules/content/">
          <channel>
            <title>Morning Brief</title>
            <itunes:author>NRK</itunes:author>
            <description><![CDATA[<p>News &amp; more</p>]]></description>
            <image><url>http://example.com/plain.jpg</url><title>Ignored</title></image>
            <itunes:image href="https://example.com/show.jpg"/>
            <item>
              <title>Episode two</title>
              <guid isPermaLink="false">ep-2</guid>
              <pubDate>Tue, 08 Dec 2026 05:00:00 +0100</pubDate>
              <enclosure url="https://cdn.example.com/2.mp3" length="12345" type="audio/mpeg"/>
              <itunes:duration>1:02:03</itunes:duration>
              <itunes:image href="https://example.com/2.jpg"/>
              <content:encoded><![CDATA[<b>Long</b>]]></content:encoded>
            </item>
            <item>
              <title>No audio, just a blog post</title>
              <guid>post-1</guid>
            </item>
            <item>
              <itunes:title>Only iTunes title</itunes:title>
              <pubDate>Mon, 7 Dec 2026 06:30 GMT</pubDate>
              <enclosure url="http://cdn.example.com/1.mp3" type="audio/mpeg"/>
              <itunes:duration>754</itunes:duration>
            </item>
          </channel>
        </rss>
    """.trimIndent()

    @Test
    fun readsChannelAndItems() {
        val f = FeedParser.parse(feed)!!
        assertEquals("Morning Brief", f.title)
        assertEquals("NRK", f.author)
        assertEquals("News & more", f.description)
        assertEquals("https://example.com/show.jpg", f.imageUrl)
        assertEquals(2, f.items.size)
        val two = f.items[0]
        assertEquals("ep-2", two.guid)
        assertEquals("Episode two", two.title)
        assertEquals("https://cdn.example.com/2.mp3", two.audioUrl)
        assertEquals(12345L, two.sizeBytes)
        assertEquals(3_723_000L, two.durationMs)
        assertEquals("https://example.com/2.jpg", two.imageUrl)
        assertEquals(1_796_702_400_000L, two.publishedAt)
        val one = f.items[1]
        assertEquals("Only iTunes title", one.title)
        // No guid: the audio URL identifies the episode.
        assertEquals("http://cdn.example.com/1.mp3", one.guid)
        assertEquals(754_000L, one.durationMs)
        assertEquals(1_796_625_000_000L, one.publishedAt)
    }

    @Test
    fun plainImageWhenNoItunesImage() {
        val f = FeedParser.parse(
            "<rss><channel><title>A</title><image><url>https://x/a.png</url></image></channel></rss>"
        )!!
        assertEquals("https://x/a.png", f.imageUrl)
        assertEquals(0, f.items.size)
    }

    @Test
    fun notAFeed() {
        assertNull(FeedParser.parse("<html><body>Hello</body></html>"))
        assertNull(FeedParser.parse("not xml at all"))
        assertNull(FeedParser.parse(""))
    }

    @Test
    fun guidFallbackIgnoresChangingTrackingValues() {
        fun feedWith(url: String) = "<rss><channel><title>A</title><item><title>One</title>" +
            "<enclosure url=\"$url\"/></item></channel></rss>"
        val first = FeedParser.parse(feedWith("https://cdn.example.com/ep1.mp3?ts=111&amp;uid=a"))!!.items.single()
        val again = FeedParser.parse(feedWith("https://cdn.example.com/ep1.mp3?ts=222&amp;uid=b"))!!.items.single()
        assertEquals(first.guid, again.guid)
        assertEquals("https://cdn.example.com/ep1.mp3", first.guid)
        // The audio link itself keeps its query: some hosts need it to serve the file.
        assertEquals("https://cdn.example.com/ep1.mp3?ts=111&uid=a", first.audioUrl)
    }

    @Test
    fun truncatedFeedKeepsFinishedItems() {
        val cut = "<rss><channel><title>A</title><item><title>One</title>" +
            "<enclosure url=\"https://x/1.mp3\"/></item><item><title>Two"
        assertEquals(listOf("One"), FeedParser.parse(cut)!!.items.map { it.title })
    }

    @Test
    fun leadingWhitespaceAndLatin1() {
        val bytes = (
            "\n  <?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" +
                "<rss><channel><title>Blåbær</title></channel></rss>"
            )
            .toByteArray(Charsets.ISO_8859_1)
        assertEquals("Blåbær", FeedParser.parse(bytes)!!.title)
    }

    @Test
    fun durations() {
        assertEquals(0L, FeedParser.parseDuration(""))
        assertEquals(45_000L, FeedParser.parseDuration("45"))
        assertEquals(125_000L, FeedParser.parseDuration("2:05"))
        assertEquals(3_605_000L, FeedParser.parseDuration("01:00:05"))
        assertEquals(90_500L, FeedParser.parseDuration("90.5"))
        assertEquals(0L, FeedParser.parseDuration("about an hour"))
    }

    @Test
    fun dates() {
        assertEquals(1_796_702_400_000L, FeedParser.parseDate("Tue, 08 Dec 2026 05:00:00 +0100"))
        assertEquals(1_796_702_400_000L, FeedParser.parseDate("Tue, 8 Dec 2026 04:00:00 GMT"))
        assertEquals(1_796_702_400_000L, FeedParser.parseDate("2026-12-08T04:00:00Z"))
        assertEquals(1_796_702_400_000L, FeedParser.parseDate("08 Dec 2026 04:00:00 +0000"))
        assertEquals(0L, FeedParser.parseDate("someday"))
    }

    @Test
    fun windows1252FeedIsReencodedAsUtf8() {
        val xml =
            "<?xml version=\"1.0\" encoding=\"windows-1252\"?>" +
                "<rss><channel><title>Caf\u00e9 \u201cX\u201d</title>" +
                "<item><title>A</title><guid>1</guid>" +
                "<enclosure url=\"https://x.test/a.mp3\" type=\"audio/mpeg\"/></item>" +
                "</channel></rss>"
        val utf8 = FeedParser.reencoded(xml.toByteArray(charset("windows-1252")))!!
        assertTrue(String(utf8, Charsets.UTF_8).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"))
        val feed = FeedParser.parse(utf8)!!
        assertEquals("Caf\u00e9 \u201cX\u201d", feed.title)
        assertEquals(1, feed.items.size)
    }

    @Test
    fun utf8FeedIsNotReencoded() {
        assertNull(FeedParser.reencoded("<?xml version=\"1.0\" encoding=\"utf-8\"?><rss/>".toByteArray()))
        assertNull(FeedParser.reencoded("<rss/>".toByteArray()))
    }

    @Test
    fun readsTheNewFeedAddress() {
        val moved = FeedParser.parse(
            "<rss xmlns:itunes=\"http://www.itunes.com/dtds/podcast-1.0.dtd\"><channel><title>A</title>" +
                "<itunes:new-feed-url> https://new.example.com/feed.xml </itunes:new-feed-url></channel></rss>"
        )!!
        assertEquals("https://new.example.com/feed.xml", moved.newFeedUrl)
        assertNull(FeedParser.parse(feed)!!.newFeedUrl)
    }

    @Test
    fun aDoctypeWithItsOwnEntitiesIsDropped() {
        val bomb = """<?xml version="1.0"?>
<!DOCTYPE rss [
  <!ENTITY a "aaaaaaaaaa">
  <!ENTITY b "&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;">
]>
<rss version="2.0"><channel><title>Safe</title>
<item><title>One</title><enclosure url="https://example.com/1.mp3" type="audio/mpeg" length="1"/></item>
</channel></rss>"""
        val feed = FeedParser.parse(bomb)!!
        assertEquals("Safe", feed.title)
        assertEquals(1, feed.items.size)
    }

    @Test
    fun aFeedWithoutDoctypeIsUntouched() {
        val bytes = "<?xml version=\"1.0\"?><rss><channel><title>A</title></channel></rss>".toByteArray()
        assertTrue(bytes.contentEquals(FeedParser.withoutDoctype(bytes)))
        val doctypeInText = "<rss><channel><title>&lt;!DOCTYPE x&gt;</title></channel></rss>".toByteArray()
        assertTrue(doctypeInText.contentEquals(FeedParser.withoutDoctype(doctypeInText)))
    }

    @Test
    fun defaultNamespaceOnRssStillReadsItems() {
        val f = FeedParser.parse(
            """<rss version="2.0" xmlns="http://backend.userland.com/rss2"><channel><title>NS</title>""" +
                """<item><title>One</title><guid>g1</guid>""" +
                """<enclosure url="https://x/1.mp3" type="audio/mpeg"/></item></channel></rss>"""
        )!!
        assertEquals("NS", f.title)
        assertEquals(listOf("One"), f.items.map { it.title })
    }

    @Test
    fun entitiesAreDecodedOnce() {
        assertEquals("Use &lt;b&gt; for bold", FeedParser.plainText("Use &amp;lt;b&amp;gt; for bold"))
        assertEquals("News & more", FeedParser.plainText("<p>News &amp; more</p>"))
    }
}
