package no.highres.audiobook.podcast

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import no.highres.audiobook.drive.SnapshotEpisode

/**
 * What library.json knew about a podcast's episodes (place, played, bookmarks), kept until the podcast's feed has
 * been read once, like [PendingFavourites]: a restored podcast has no episodes to mark before that (ADR 0005).
 */
class PendingListening(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SnapshotEpisode.serializer())

    fun put(podcastId: String, episodes: List<SnapshotEpisode>) {
        if (episodes.isEmpty()) return
        prefs.edit { putString(podcastId, json.encodeToString(serializer, episodes)) }
    }

    fun get(podcastId: String): List<SnapshotEpisode> = prefs.getString(podcastId, null)
        ?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }
        .orEmpty()

    fun clear(podcastId: String) = prefs.edit { remove(podcastId) }

    private companion object {
        const val PREFS = "pending_listening"
    }
}
