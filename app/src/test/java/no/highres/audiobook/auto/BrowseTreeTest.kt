package no.highres.audiobook.auto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseTreeTest {
    private fun entry(
        id: String,
        title: String = id,
        subtitle: String = "",
        lastPlayedAt: Long? = null,
        started: Boolean = false,
        finished: Boolean = false,
        playable: Boolean = true
    ) = CarEntry(id, title, subtitle, lastPlayedAt, started, finished, playable, progress = 0f)

    @Test
    fun tabsAreInOrder() {
        assertEquals(listOf("continue", "upnext", "books", "podcasts"), BrowseIds.TABS)
    }

    @Test
    fun idsRoundTrip() {
        assertEquals("b1", BrowseIds.itemIdOf(BrowseIds.item("b1")))
        assertEquals("ep_9", BrowseIds.itemIdOf(BrowseIds.queued("ep_9")))
        assertTrue(BrowseIds.isQueued(BrowseIds.queued("ep_9")))
        assertEquals("p1", BrowseIds.podcastIdOf(BrowseIds.podcast("p1")))
        assertNull(BrowseIds.itemIdOf(BrowseIds.podcast("p1")))
        assertNull(BrowseIds.itemIdOf("item:"))
        assertNull(BrowseIds.podcastIdOf(BrowseIds.BOOKS))
    }

    @Test
    fun continueHasStartedUnfinishedPlayableItemsNewestFirst() {
        val list = listOf(
            entry("old", lastPlayedAt = 1, started = true),
            entry("new", lastPlayedAt = 3, started = true),
            entry("done", lastPlayedAt = 4, started = true, finished = true),
            entry("drive", lastPlayedAt = 5, started = true, playable = false),
            entry("fresh"),
            entry("ep", lastPlayedAt = 2, started = true)
        )
        assertEquals(listOf("new", "ep", "old"), BrowseTree.continueListening(list).map { it.id })
        assertEquals(listOf("new"), BrowseTree.continueListening(list, limit = 1).map { it.id })
    }

    @Test
    fun booksPutTheLastPlayedFirstThenTitles() {
        val list = listOf(
            entry("c", title = "Charlie"),
            entry("a", title = "alpha"),
            entry("x", title = "Xray", lastPlayedAt = 10),
            entry("gone", title = "Beta", playable = false)
        )
        assertEquals(listOf("x", "a", "c"), BrowseTree.books(list).map { it.id })
    }

    @Test
    fun voiceSearchMatchesTitleOrAuthorAndPrefersUnfinished() {
        val list = listOf(
            entry("1", title = "Snømannen", subtitle = "Jo Nesbø", finished = true, lastPlayedAt = 9),
            entry("2", title = "Flaggermusmannen", subtitle = "Jo Nesbø"),
            entry("3", title = "Dune", subtitle = "Frank Herbert")
        )
        assertEquals(listOf("2", "1"), BrowseTree.search("nesbo", list).map { it.id })
        assertEquals(listOf("1"), BrowseTree.search("snomannen", list).map { it.id })
        assertEquals(emptyList<String>(), BrowseTree.search("  ", list).map { it.id })
    }

    @Test
    fun booksAndPodcastsAreGridsTheRestRows() {
        assertEquals(BrowseTree.Layout.GRID, BrowseTree.layoutOf(BrowseIds.BOOKS))
        assertEquals(BrowseTree.Layout.GRID, BrowseTree.layoutOf(BrowseIds.PODCASTS))
        assertEquals(BrowseTree.Layout.LIST, BrowseTree.layoutOf(BrowseIds.CONTINUE))
        assertEquals(BrowseTree.Layout.LIST, BrowseTree.layoutOf(BrowseIds.UP_NEXT))
    }
}
