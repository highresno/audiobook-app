package no.highres.audiobook.podcast

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.net.await
import no.highres.audiobook.net.bytesCapped
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches an episode's feed chapters and transcript, and keeps a copy next to the podcast's other files so they
 * are there offline and fetched once. Unfollowing a podcast deletes them with its folder.
 */
class EpisodeExtras(private val context: Context, private val http: OkHttpClient) {
    /** The chapters at [url], or an empty list when there are none or they can't be fetched. */
    suspend fun chapters(podcastId: String, episodeId: String, url: String): List<FeedChapters.Entry> {
        val text = cached(podcastId, episodeId, "chapters.json", url) ?: return emptyList()
        return FeedChapters.parse(text)
    }

    /** The transcript at [url] as lines, or null when it can't be fetched. */
    suspend fun transcript(podcastId: String, episodeId: String, url: String, type: String?): List<Transcript.Line>? {
        val text = cached(podcastId, episodeId, "transcript", url) ?: return null
        return Transcript.parse(text, type)
    }

    /** The text at [url], from the phone's copy when it was fetched from the same address before. */
    private suspend fun cached(podcastId: String, episodeId: String, name: String, url: String): String? =
        withContext(Dispatchers.IO) {
            val dir = File(Podcasts.podcastDir(context, podcastId), "extras").apply { mkdirs() }
            val file = File(dir, "$episodeId.$name")
            val source = File(dir, "$episodeId.$name.url")
            if (file.exists() && source.exists() && source.readText() == url) return@withContext file.readText()
            val text = fetch(url) ?: return@withContext null
            runCatching {
                file.writeText(text)
                source.writeText(url)
            }
            text
        }

    private suspend fun fetch(url: String): String? = try {
        val request = Request.Builder().url(url).header("User-Agent", Podcasts.USER_AGENT).build()
        http.newCall(request).await().use { r ->
            if (!r.isSuccessful) null else r.body.bytesCapped(MAX_BYTES).toString(Charsets.UTF_8)
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val MAX_BYTES = 8L * 1024 * 1024
    }
}
