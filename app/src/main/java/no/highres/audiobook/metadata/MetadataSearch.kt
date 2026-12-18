package no.highres.audiobook.metadata

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import no.highres.audiobook.net.Http
import no.highres.audiobook.net.MAX_IMAGE_BYTES
import no.highres.audiobook.net.MAX_JSON_BYTES
import no.highres.audiobook.net.await
import no.highres.audiobook.net.bytesCapped
import no.highres.audiobook.net.stringCapped
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Looks a book up in Google Books, Apple Books (iTunes Search) and Open Library, in that order of trust.
 * Each source fails quietly. When none of them could be reached at all (offline), [Unreachable] is thrown, so
 * the screen can say "can't search right now" instead of "no matches".
 */
class MetadataSearch(
    private val http: OkHttpClient = defaultClient(),
    /** Cover images can be several MB on mobile data: they get far longer than a search answer. */
    private val imageHttp: OkHttpClient = imageClient()
) {
    suspend fun search(title: String, author: String): List<MetadataMatch> = coroutineScope {
        val q = listOf(title, author).filter { it.isNotBlank() }.joinToString(" ")
        if (q.isBlank()) return@coroutineScope emptyList()
        val sources = listOf(
            async { lookUp(googleUrl(title, author), MetadataParsers::googleBooks) },
            async { lookUp(itunesUrl(q), MetadataParsers::itunes) },
            async { lookUp(openLibraryUrl(title, author), MetadataParsers::openLibrary) }
        ).awaitAll()
        if (sources.all { it == null }) throw Unreachable()
        sources.filterNotNull().flatten().distinctBy {
            "${it.title.lowercase()}|${it.author.lowercase()}|${it.coverUrl}"
        }
    }

    /**
     * "Search the web" for a cover: any words (a title, an author, a series), answered with the covers that Google
     * Books, Apple Books and Open Library have for them. Only matches with a cover count; each cover once. No API
     * keys are needed.
     */
    suspend fun covers(query: String): List<MetadataMatch> = coroutineScope {
        val q = query.trim()
        if (q.isBlank()) return@coroutineScope emptyList()
        val n = MAX_COVERS_PER_SOURCE
        val sources = listOf(
            async { lookUp(googleFreeUrl(q), MetadataParsers::googleBooks, n) },
            async { lookUp(itunesUrl(q, "audiobook", n), MetadataParsers::itunes, n) },
            async { lookUp(itunesUrl(q, "ebook", n), MetadataParsers::itunes, n) },
            async { lookUp(openLibraryFreeUrl(q), MetadataParsers::openLibrary, n) }
        ).awaitAll()
        if (sources.all { it == null }) throw Unreachable()
        CoverResults.merge(sources.filterNotNull())
    }

    /** Downloads image bytes, or null. */
    suspend fun download(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            imageHttp.newCall(Request.Builder().url(url).build()).await().use { r ->
                if (r.isSuccessful) r.body.bytesCapped(MAX_IMAGE_BYTES) else null
            }
        }.getOrNull()
    }

    /** No source answered at all: the phone is offline or the services are down. */
    class Unreachable : java.io.IOException("No book details service could be reached")

    /**
     * One source: an error page or a body that isn't the JSON we expect gives no matches, never a crash.
     * Null when the source could not be reached or answered with an error.
     */
    private suspend fun lookUp(
        url: String,
        parse: (String) -> List<MetadataMatch>,
        limit: Int = MAX_PER_SOURCE
    ): List<MetadataMatch>? {
        val body = fetch(url) ?: return null
        return runCatching { parse(body) }.getOrDefault(emptyList()).take(limit)
    }

    private suspend fun fetch(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).await().use { r ->
                if (r.isSuccessful) r.body.stringCapped(MAX_JSON_BYTES) else null
            }
        }.getOrNull()
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun googleUrl(title: String, author: String): String {
        // A blank title would send a bare "intitle:", which Google answers with noise.
        val q = listOfNotNull(
            title.takeIf { it.isNotBlank() }?.let { "intitle:$it" },
            author.takeIf { it.isNotBlank() }?.let { "inauthor:$it" }
        ).joinToString(" ")
        return "https://www.googleapis.com/books/v1/volumes?maxResults=5&q=${enc(q)}"
    }

    private fun itunesUrl(q: String, media: String = "audiobook", limit: Int = 5) =
        "https://itunes.apple.com/search?media=$media&entity=$media&limit=$limit&term=${enc(q)}"

    private fun googleFreeUrl(q: String) =
        "https://www.googleapis.com/books/v1/volumes?maxResults=$MAX_COVERS_PER_SOURCE&q=${enc(q)}"

    private fun openLibraryFreeUrl(q: String) =
        "https://openlibrary.org/search.json?limit=$MAX_COVERS_PER_SOURCE&fields=title,author_name,cover_i," +
            "first_publish_year&q=${enc(q)}"

    private fun openLibraryUrl(title: String, author: String): String {
        val a = if (author.isNotBlank()) "&author=${enc(author)}" else ""
        return "https://openlibrary.org/search.json?limit=5&fields=title,author_name,cover_i,first_publish_year," +
            "subject&title=${enc(title)}$a"
    }

    companion object {
        private const val MAX_PER_SOURCE = 4
        private const val MAX_COVERS_PER_SOURCE = 12

        fun defaultClient(): OkHttpClient = Http.base.newBuilder()
            .callTimeout(5, TimeUnit.SECONDS)
            .build()

        fun imageClient(): OkHttpClient = Http.base.newBuilder()
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }
}
