package no.highres.audiobook.auto

import no.highres.audiobook.ui.library.LibrarySearch

/** The ids of the car's browse tree. A playable row's id says which tab it came from and which item it is. */
object BrowseIds {
    const val ROOT = "root"
    const val CONTINUE = "continue"
    const val UP_NEXT = "upnext"
    const val BOOKS = "books"
    const val PODCASTS = "podcasts"

    /** The one-row root that Android 10-12's media resumption card asks for (`isRecent`). */
    const val RECENT = "recent"

    /** The car's tabs, in order. */
    val TABS = listOf(CONTINUE, UP_NEXT, BOOKS, PODCASTS)

    private const val ITEM = "item:"
    private const val QUEUED = "queued:"
    private const val PODCAST = "podcast:"

    fun item(itemId: String) = ITEM + itemId

    /** An Up next row: playing it also takes it out of Up next, as Play now does on the phone. */
    fun queued(itemId: String) = QUEUED + itemId

    fun podcast(podcastId: String) = PODCAST + podcastId

    /** The book or episode id of a playable row, or null for anything else. */
    fun itemIdOf(mediaId: String): String? = when {
        mediaId.startsWith(ITEM) -> mediaId.removePrefix(ITEM)
        mediaId.startsWith(QUEUED) -> mediaId.removePrefix(QUEUED)
        else -> null
    }?.takeIf { it.isNotEmpty() }

    fun isQueued(mediaId: String) = mediaId.startsWith(QUEUED)

    fun podcastIdOf(mediaId: String): String? =
        mediaId.takeIf { it.startsWith(PODCAST) }?.removePrefix(PODCAST)?.takeIf { it.isNotEmpty() }
}

/** A book or an episode as the car lists it. [playable] is false for a book that is only in Google Drive. */
data class CarEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val lastPlayedAt: Long?,
    val started: Boolean,
    val finished: Boolean,
    val playable: Boolean,
    val progress: Float
)

/** What goes into each tab of the car's browse tree. Pure, so it is tested without a car. */
object BrowseTree {
    /** How the car lays out a tab: covers in a grid, or rows. */
    enum class Layout { GRID, LIST }

    /**
     * Books and Podcasts are best picked by their covers; Continue and Up next are short lists read top to bottom,
     * with progress, so they are rows.
     */
    fun layoutOf(tabId: String): Layout = when (tabId) {
        BrowseIds.BOOKS, BrowseIds.PODCASTS -> Layout.GRID
        else -> Layout.LIST
    }

    const val CONTINUE_LIMIT = 10
    const val EPISODES_PER_PODCAST = 30
    const val SEARCH_LIMIT = 20

    /** Started and not finished, listened to most recently first. */
    fun continueListening(entries: List<CarEntry>, limit: Int = CONTINUE_LIMIT): List<CarEntry> = entries
        .filter { it.playable && it.started && !it.finished && it.lastPlayedAt != null }
        .sortedByDescending { it.lastPlayedAt }
        .take(limit)

    /** Every book on the phone: the one listened to most recently first, then the rest by title. */
    fun books(books: List<CarEntry>): List<CarEntry> = books
        .filter { it.playable }
        .sortedWith(compareByDescending<CarEntry> { it.lastPlayedAt ?: 0L }.thenBy { it.title.lowercase() })

    /** Voice search: the same matching as the Library search, over title and author or podcast. */
    fun search(query: String, entries: List<CarEntry>, limit: Int = SEARCH_LIMIT): List<CarEntry> {
        if (query.isBlank()) return emptyList()
        return entries
            .filter { it.playable && LibrarySearch.matches(query, it.title, it.subtitle) }
            // Unfinished first, then what was played most recently.
            .sortedWith(compareBy<CarEntry> { it.finished }.thenByDescending { it.lastPlayedAt ?: 0L })
            .take(limit)
    }
}
