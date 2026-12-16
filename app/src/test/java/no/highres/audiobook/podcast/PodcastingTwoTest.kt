package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feed chapters and transcript links in feeds, and reading the chapters themselves. */
class PodcastingTwoTest {
    private val feed = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:podcast="https://podcastindex.org/namespace/1.0">
          <channel>
            <title>Show</title>
            <item>
              <title>With extras</title>
              <guid>e1</guid>
              <enclosure url="https://cdn.example.com/1.mp3" type="audio/mpeg"/>
              <podcast:chapters url="https://example.com/1.json" type="application/json+chapters"/>
              <podcast:transcript url="https://example.com/1.html" type="text/html"/>
              <podcast:transcript url="https://example.com/1.vtt" type="text/vtt"/>
              <podcast:transcript url="https://example.com/1.srt" type="application/x-subrip"/>
            </item>
            <item>
              <title>Plain</title>
              <guid>e2</guid>
              <enclosure url="https://cdn.example.com/2.mp3" type="audio/mpeg"/>
              <podcast:chapters url="file:///sdcard/evil.json" type="application/json+chapters"/>
            </item>
          </channel>
        </rss>
    """.trimIndent()

    @Test
    fun theChaptersLinkAndTheBestTranscriptAreKept() {
        val items = FeedParser.parse(feed)!!.items
        assertEquals("https://example.com/1.json", items[0].chaptersUrl)
        assertEquals("https://example.com/1.vtt", items[0].transcriptUrl)
        assertEquals("text/vtt", items[0].transcriptType)
    }

    @Test
    fun linksThatAreNotWebAddressesAreIgnored() {
        val items = FeedParser.parse(feed)!!.items
        assertNull(items[1].chaptersUrl)
        assertNull(items[1].transcriptUrl)
    }

    private val chapters = """
        {"version": "1.2.0", "chapters": [
          {"startTime": 0, "title": "Intro", "img": "https://example.com/a.jpg"},
          {"startTime": 95.5, "title": "Sponsor", "toc": false},
          {"startTime": 60, "title": ""},
          {"startTime": 300, "title": "Interview", "endTime": 280}
        ]}
    """.trimIndent()

    @Test
    fun chaptersComeInTimeOrderWithoutHiddenOnes() {
        val entries = FeedChapters.parse(chapters)
        assertEquals(listOf(0L, 60_000L, 300_000L), entries.map { it.startMs })
        assertEquals("https://example.com/a.jpg", entries[0].imageUrl)
    }

    @Test
    fun eachChapterEndsAtTheNextAndTheLastAtTheEpisodesEnd() {
        val shown = FeedChapters.toChapters(FeedChapters.parse(chapters), "ep", 1_000_000) { "Chapter $it" }
        assertEquals(listOf(60_000L, 300_000L, 1_000_000L), shown.map { it.chapter.endMs })
        assertEquals("Chapter 2", shown[1].chapter.title)
        assertEquals(listOf(0, 1, 2), shown.map { it.chapter.index })
    }

    @Test
    fun theLastChapterGetsAShortEndWhileTheLengthIsUnknown() {
        val shown = FeedChapters.toChapters(FeedChapters.parse(chapters), "ep", 0) { "Chapter $it" }
        assertEquals(301_000L, shown.last().chapter.endMs)
    }

    @Test
    fun textThatIsNotChaptersGivesNone() {
        assertTrue(FeedChapters.parse("<html>").isEmpty())
        assertTrue(FeedChapters.parse("{\"chapters\": 3}").isEmpty())
    }
}
