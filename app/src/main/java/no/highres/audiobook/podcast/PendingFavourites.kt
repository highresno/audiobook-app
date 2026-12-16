package no.highres.audiobook.podcast

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import no.highres.audiobook.drive.SnapshotFavourite

/**
 * Favourite episodes of a podcast brought back from library.json, kept until the podcast's feed has been read once.
 * A restored podcast has no episodes yet, so its favourites can only be marked after that first refresh.
 */
class PendingFavourites(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SnapshotFavourite.serializer())

    fun put(podcastId: String, favourites: List<SnapshotFavourite>) {
        if (favourites.isEmpty()) return
        prefs.edit { putString(podcastId, json.encodeToString(serializer, favourites)) }
    }

    fun get(podcastId: String): List<SnapshotFavourite> = prefs.getString(podcastId, null)
        ?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }
        .orEmpty()

    fun clear(podcastId: String) = prefs.edit { remove(podcastId) }

    private companion object {
        const val PREFS = "pending_favourites"
    }
}

/** Pure matching of backed-up favourites to stored episodes, kept apart so it can be tested without a phone. */
object FavouriteRestore {
    /**
     * For each favourite that is now a stored episode of [podcastId], that episode's id and when it became a
     * favourite. By guid first, then by audio address (the rule feed refreshes use), so a show that moved host and
     * rewrote its guids keeps its favourites. Favourites no longer in the feed are left out.
     */
    fun match(
        podcastId: String,
        favourites: List<SnapshotFavourite>,
        stored: List<EpisodeMatch.Stored>
    ): Map<String, Long> {
        val ids = stored.map { it.id }.toSet()
        val byAddress = stored.groupBy { EpisodeMatch.addressKey(it.audioUrl) }
        val out = mutableMapOf<String, Long>()
        for (f in favourites) {
            val id = PodcastIds.episodeId(podcastId, f.guid).takeIf { it in ids }
                ?: byAddress[EpisodeMatch.addressKey(f.audioUrl)]?.firstOrNull()?.id
                ?: continue
            out[id] = maxOf(out[id] ?: 0L, f.at)
        }
        return out
    }
}
