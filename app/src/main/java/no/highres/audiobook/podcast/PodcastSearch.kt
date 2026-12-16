package no.highres.audiobook.podcast

import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import no.highres.audiobook.net.MAX_JSON_BYTES
import no.highres.audiobook.net.await
import no.highres.audiobook.net.stringCapped
import okhttp3.OkHttpClient
import okhttp3.Request

/** A podcast found in the iTunes catalogue. */
data class PodcastHit(
    val title: String,
    val author: String,
    val feedUrl: String,
    val imageUrl: String?,
    val episodes: Int
)

/** Searches Apple's free iTunes Search API for podcasts. */
class PodcastSearch(private val http: OkHttpClient) {
    /** Throws [IOException] when the search could not run, so the UI can tell "no results" from "offline". */
    suspend fun search(term: String): List<PodcastHit> = withContext(Dispatchers.IO) {
        val q = term.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val url = "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=25&term=" +
            URLEncoder.encode(q, "UTF-8")
        http.newCall(Request.Builder().url(url).build()).await().use { r ->
            if (!r.isSuccessful) throw IOException("Search failed: ${r.code}")
            parse(r.body.stringCapped(MAX_JSON_BYTES))
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        private fun JsonElement?.str() = (this as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

        /**
         * The artwork of the hit that is this podcast: the same feed address, or else the same title by the same
         * publisher (or, when the feed names none, the only hit with that title). Null when none matches surely.
         */
        fun coverFor(hits: List<PodcastHit>, feedUrl: String, title: String, author: String): String? {
            val key = PodcastIds.feedKey(feedUrl)
            hits.firstOrNull { PodcastIds.feedKey(it.feedUrl) == key }?.let { return it.imageUrl }
            val sameTitle = hits.filter { it.title.trim().equals(title.trim(), ignoreCase = true) }
            val match = if (author.isNotBlank()) {
                sameTitle.firstOrNull { it.author.trim().equals(author.trim(), ignoreCase = true) }
            } else {
                sameTitle.singleOrNull()
            }
            return match?.imageUrl
        }

        /** Pure: turns an iTunes Search response into hits. Results without a feed can't be followed and are dropped. */
        fun parse(body: String): List<PodcastHit> {
            val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
            val results = root["results"] as? JsonArray ?: return emptyList()
            return results.mapNotNull { r ->
                val o = r as? JsonObject ?: return@mapNotNull null
                val feed = o["feedUrl"].str() ?: return@mapNotNull null
                PodcastHit(
                    title = o["collectionName"].str() ?: o["trackName"].str() ?: return@mapNotNull null,
                    author = o["artistName"].str().orEmpty(),
                    feedUrl = feed,
                    imageUrl = (o["artworkUrl600"] ?: o["artworkUrl100"]).str()?.replace("http://", "https://"),
                    episodes = (o["trackCount"] as? JsonPrimitive)?.intOrNull ?: 0
                )
            }.distinctBy { it.feedUrl }
        }
    }
}
