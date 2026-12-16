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
    suspend fun chapters(podcastId: String, episodeId: String, url: String): List<FeedChapters.Entry> =
        cached(podcastId, episodeId, "chapters.json", url) { FeedChapters.parse(it).ifEmpty { null } }.orEmpty()

    /** The transcript at [url] as lines, or null when it can't be fetched or read. */
    suspend fun transcript(podcastId: String, episodeId: String, url: String, type: String?): List<Transcript.Line>? =
        cached(podcastId, episodeId, "transcript", url) { Transcript.parse(it, type).ifEmpty { null } }

    /**
     * [read] applied to the text at [url], from the phone's copy when it was fetched from the same address before.
     * Only text that [read] understands is kept, so an error page is fetched again next time. Never throws.
     */
    private suspend fun <T : Any> cached(
        podcastId: String,
        episodeId: String,
        name: String,
        url: String,
        read: (String) -> T?
    ): T? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(Podcasts.podcastDir(context, podcastId), "extras").apply { mkdirs() }
            val file = File(dir, "$episodeId.$name")
            val source = File(dir, "$episodeId.$name.url")
            if (file.exists() && source.exists() && source.readText() == url) {
                read(file.readText())?.let { return@runCatching it }
            }
            val text = fetch(url) ?: return@runCatching null
            val parsed = read(text) ?: return@runCatching null
            runCatching {
                file.writeText(text)
                source.writeText(url)
            }
            parsed
        }.getOrNull()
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
