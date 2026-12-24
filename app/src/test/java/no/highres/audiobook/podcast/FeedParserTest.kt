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

    @Test
    fun readsAtomFeeds() {
        val f = FeedParser.parse(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Atom Cast</title>
              <subtitle>Talk in Atom</subtitle>
              <author><name>Jane Host</name></author>
              <icon>https://example.com/icon.png</icon>
              <logo>https://example.com/logo.png</logo>
              <link rel="self" href="https://example.com/feed.atom"/>
              <entry>
                <title type="html">First &amp; best</title>
                <id>urn:uuid:1</id>
                <updated>2026-12-01T10:00:00Z</updated>
                <published>2026-11-30T08:00:00+01:00</published>
                <author><name>Guest</name></author>
                <link rel="alternate" href="https://example.com/1"/>
                <link rel="enclosure" href="https://cdn.example.com/1.mp3" type="audio/mpeg" length="999"/>
              </entry>
              <entry>
                <title>Only updated</title>
                <id>urn:uuid:2</id>
                <updated>2026-12-02T10:00:00Z</updated>
                <link rel="enclosure" href="https://cdn.example.com/2.m4a" type="audio/mp4"/>
              </entry>
              <entry><title>No audio</title><id>urn:uuid:3</id></entry>
            </feed>
            """.trimIndent()
        )!!
        assertEquals("Atom Cast", f.title)
        assertEquals("Jane Host", f.author)
        assertEquals("Talk in Atom", f.description)
        assertEquals("https://example.com/logo.png", f.imageUrl)
        assertEquals(listOf("urn:uuid:1", "urn:uuid:2"), f.items.map { it.guid })
        val one = f.items[0]
        assertEquals("First & best", one.title)
        assertEquals("https://cdn.example.com/1.mp3", one.audioUrl)
        assertEquals(999L, one.sizeBytes)
        assertEquals(1_796_022_000_000L, one.publishedAt)
        assertEquals(1_796_205_600_000L, f.items[1].publishedAt)
    }

    @Test
    fun anHtmlPageIsNotAFeed() {
        assertNull(FeedParser.parse("<html><head><title>My show</title></head><body>Hi</body></html>"))
    }

    @Test
    fun findsTheShowImageWithoutItunes() {
        fun image(tags: String) = FeedParser.parse(
            """<rss version="2.0" xmlns:podcast="https://podcastindex.org/namespace/1.0"""" +
                """ xmlns:media="http://search.yahoo.com/mrss/"><channel><title>T</title>$tags</channel></rss>"""
        )!!.imageUrl
        assertEquals("https://x/thumb.jpg", image("""<media:thumbnail url="https://x/thumb.jpg"/>"""))
        assertEquals(
            "https://x/rss.jpg",
            image("""<media:thumbnail url="https://x/thumb.jpg"/><image><url>https://x/rss.jpg</url></image>""")
        )
        // The banner and the social card are not covers; of the square ones the widest wins.
        assertEquals(
            "https://x/big.jpg",
            image(
                """<podcast:image href="https://x/banner.jpg" aspect-ratio="4/1" width="3000"/>""" +
                    """<podcast:image href="https://x/social.jpg" purpose="social" width="3000"/>""" +
                    """<podcast:image href="https://x/small.jpg" width="600"/>""" +
                    """<podcast:image href="https://x/big.jpg" width="3000" purpose="artwork"/>""" +
                    """<image><url>https://x/rss.jpg</url></image>"""
            )
        )
        assertEquals(
            "https://x/1500.jpg",
            image("""<podcast:images srcset="https://x/600.jpg 600w, https://x/1500.jpg 1500w"/>""")
        )
        assertEquals("https://x/art.png", image("""<media:content url="https://x/art.png" medium="image"/>"""))
        // Nothing on the phone.
        assertNull(image("""<media:thumbnail url="file:///sdcard/x.jpg"/>"""))
    }

    @Test
    fun itunesImageStillWinsOverNewerTags() {
        val f = FeedParser.parse(
            """<rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"""" +
                """ xmlns:podcast="https://podcastindex.org/namespace/1.0"><channel><title>T</title>""" +
                """<podcast:image href="https://x/p.jpg" width="3000"/><itunes:image href="https://x/i.jpg"/>""" +
                """</channel></rss>"""
        )!!
        assertEquals("https://x/i.jpg", f.imageUrl)
    }

    @Test
    fun readsMediaRssEpisodes() {
        val f = FeedParser.parse(
            """<rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel><title>M</title>""" +
                """<item><title>Media only</title><guid>m1</guid>""" +
                """<media:group><media:content url="https://x/ep.jpg" type="image/jpeg"/>""" +
                """<media:content url="https://x/ep.mp3" type="audio/mpeg" fileSize="42" duration="61"/>""" +
                """<media:thumbnail url="https://x/thumb.jpg"/></media:group></item>""" +
                """<item><title>Enclosure wins</title><guid>m2</guid>""" +
                """<media:content url="https://x/other.mp3" type="audio/mpeg"/>""" +
                """<enclosure url="https://x/real.mp3" type="audio/mpeg" length="7"/></item>""" +
                """</channel></rss>"""
        )!!
        val one = f.items[0]
        assertEquals("https://x/ep.mp3", one.audioUrl)
        assertEquals("audio/mpeg", one.mimeType)
        assertEquals(42L, one.sizeBytes)
        assertEquals(61_000L, one.durationMs)
        assertEquals("https://x/thumb.jpg", one.imageUrl)
        assertEquals("https://x/real.mp3", f.items[1].audioUrl)
        assertEquals(7L, f.items[1].sizeBytes)
    }

    @Test
    fun anEpisodesDescriptionIsPlainAndShort() {
        fun item(inner: String) = FeedParser.parse(
            "<rss><channel><title>A</title><item><title>One</title><enclosure url=\"https://x/1.mp3\"/>$inner</item>" +
                "</channel></rss>"
        )!!.items.single().description
        assertEquals("Rain & wind", item("<description>&lt;p&gt;Rain &amp;amp; wind&lt;/p&gt;</description>"))
        assertEquals("", item(""))
        assertTrue(item("<description>${"word ".repeat(400)}</description>").length <= 401)
    }
}
