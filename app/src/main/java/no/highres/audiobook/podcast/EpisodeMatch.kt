package no.highres.audiobook.podcast

/**
 * Finds which stored episode a feed item is. Mostly by guid, but hosts sometimes rewrite every guid when a show
 * moves; then the same audio address (without tracking values) still says it is the same episode, so it keeps its
 * played state, position and bookmarks instead of coming back as new.
 */
object EpisodeMatch {
    /** A stored episode: its id and its audio address. */
    data class Stored(val id: String, val audioUrl: String)

    /** The audio address without scheme, query, fragment or case, so tracking values never make it look new. */
    fun addressKey(url: String): String = url.substringBefore('#').substringBefore('?').lowercase()
        .removePrefix("https://").removePrefix("http://").trimEnd('/')

    /**
     * The stored episode library.json's [guid] and [audioUrl] point at, or null when the feed no longer lists it.
     * [byAddress] is [stored] grouped by [addressKey], made once for a whole restore.
     */
    fun find(
        podcastId: String,
        guid: String,
        audioUrl: String,
        ids: Set<String>,
        byAddress: Map<String, List<Stored>>
    ): String? = PodcastIds.episodeId(podcastId, guid).takeIf { it in ids }
        ?: byAddress[addressKey(audioUrl)]?.firstOrNull()?.id

    /** For each feed item, in order, the id of the stored episode it is, or null when it is new. */
    fun match(podcastId: String, items: List<FeedItem>, stored: List<Stored>): List<String?> {
        val ids = stored.map { it.id }.toSet()
        val byAddress = stored.groupBy { addressKey(it.audioUrl) }
        val taken = mutableSetOf<String>()
        // Guids first, so an address match never steals a row another item owns by guid.
        val byGuid = items.map { item -> PodcastIds.episodeId(podcastId, item.guid).takeIf { it in ids } }
        byGuid.filterNotNull().forEach { taken += it }
        return items.mapIndexed { i, item ->
            byGuid[i] ?: byAddress[addressKey(item.audioUrl)]?.map { it.id }?.firstOrNull { it !in taken }
                ?.also { taken += it }
        }
    }
}
