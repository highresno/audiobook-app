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

    @Test
    fun coverComesFromTheSamePodcastOnly() {
        val hits = listOf(
            PodcastHit("Morning Brief", "Someone else", "https://other.example.com/rss", "https://img/other.jpg", 1),
            PodcastHit("Morning Brief", "NRK", "https://feed.example.com/rss", "https://img/nrk.jpg", 1),
            PodcastHit("Evening", "NRK", "https://evening.example.com/rss", "https://img/evening.jpg", 1)
        )
        assertEquals(
            "https://img/nrk.jpg",
            PodcastSearch.coverFor(hits, "http://FEED.example.com/rss/", "Whatever", "")
        )
        assertEquals("https://img/nrk.jpg", PodcastSearch.coverFor(hits, "https://moved/rss", "morning brief", "nrk"))
        // Two shows share the title and the feed names no publisher: no guess.
        assertEquals(null, PodcastSearch.coverFor(hits, "https://moved/rss", "Morning Brief", ""))
        assertEquals("https://img/evening.jpg", PodcastSearch.coverFor(hits, "https://moved/rss", "Evening", ""))
    }
}
