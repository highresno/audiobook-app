package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Test

class PodcastSearchTest {
    @Test
    fun parsesResultsWithFeeds() {
        val body = """
            {"resultCount":3,"results":[
              {"collectionName":"Morning Brief","artistName":"NRK","feedUrl":"https://feed.example.com/rss",
               "artworkUrl100":"http://img/100.jpg","artworkUrl600":"http://img/600.jpg","trackCount":120},
              {"collectionName":"No feed","artistName":"Apple"},
              {"collectionName":"Duplicate","feedUrl":"https://feed.example.com/rss"}
            ]}
        """.trimIndent()
        assertEquals(
            listOf(PodcastHit("Morning Brief", "NRK", "https://feed.example.com/rss", "https://img/600.jpg", 120)),
            PodcastSearch.parse(body)
        )
    }

    @Test
    fun brokenBody() {
        assertEquals(emptyList<PodcastHit>(), PodcastSearch.parse("<html>"))
        assertEquals(emptyList<PodcastHit>(), PodcastSearch.parse("{}"))
    }
}
