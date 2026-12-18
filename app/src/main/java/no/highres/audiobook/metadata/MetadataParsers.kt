package no.highres.audiobook.metadata

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Turns catalogue responses into [MetadataMatch]es. Pure, so it is unit tested without network. */
object MetadataParsers {
    private val json = Json { ignoreUnknownKeys = true }

    private fun JsonElement?.obj() = this as? JsonObject
    private fun JsonElement?.arr() = this as? JsonArray
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    fun googleBooks(body: String): List<MetadataMatch> {
        val items = json.parseToJsonElement(body).obj()?.get("items").arr() ?: return emptyList()
        return items.mapNotNull { item ->
            val info = item.obj()?.get("volumeInfo").obj() ?: return@mapNotNull null
            val title = listOfNotNull(info["title"].str(), info["subtitle"].str()).joinToString(": ")
            if (title.isEmpty()) return@mapNotNull null
            val authors = info["authors"].arr()?.mapNotNull { it.str() }.orEmpty().joinToString(", ")
            val links = info["imageLinks"].obj()
            val cover = (links?.get("extraLarge") ?: links?.get("large") ?: links?.get("thumbnail")).str()
                ?.replace("http://", "https://")
                ?.replace("&edge=curl", "")
            MetadataMatch.of(
                title,
                authors,
                cover,
                MetadataMatch.Source.GOOGLE_BOOKS,
                info["publishedDate"].str()?.take(4),
                genreOf(info["categories"].arr()?.mapNotNull { it.str() })
            )
        }
    }

    fun itunes(body: String): List<MetadataMatch> {
        val results = json.parseToJsonElement(body).obj()?.get("results").arr() ?: return emptyList()
        return results.mapNotNull { r ->
            val o = r.obj() ?: return@mapNotNull null
            val title = (o["collectionName"] ?: o["trackName"]).str() ?: return@mapNotNull null
            val cover = o["artworkUrl100"].str()?.replace("100x100", "600x600")
            MetadataMatch.of(
                title,
                o["artistName"].str().orEmpty(),
                cover,
                MetadataMatch.Source.ITUNES,
                o["releaseDate"].str()?.take(4),
                genreOf(
                    listOfNotNull(o["primaryGenreName"].str()) + o["genres"].arr()?.mapNotNull {
                        it.str()
                    }.orEmpty()
                )
            )
        }
    }

    fun openLibrary(body: String): List<MetadataMatch> {
        val docs = json.parseToJsonElement(body).obj()?.get("docs").arr() ?: return emptyList()
        return docs.mapNotNull { d ->
            val o = d.obj() ?: return@mapNotNull null
            val title = o["title"].str() ?: return@mapNotNull null
            val authors = o["author_name"].arr()?.mapNotNull { it.str() }.orEmpty().take(2).joinToString(", ")
            val coverId = (o["cover_i"] as? JsonPrimitive)?.intOrNull
            MetadataMatch.of(
                title,
                authors,
                coverId?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" },
                MetadataMatch.Source.OPEN_LIBRARY,
                (o["first_publish_year"] as? JsonPrimitive)?.contentOrNull,
                genreOf(o["subject"].arr()?.mapNotNull { it.str() }?.take(MAX_SUBJECTS))
            )
        }
    }

    /** Several genres or subjects as one line, each once, or null when there are none. */
    private fun genreOf(parts: List<String>?): String? = parts.orEmpty()
        .filter { it.isNotBlank() && !it.equals("Books", ignoreCase = true) }
        .distinctBy { it.lowercase() }
        .joinToString(", ")
        .ifEmpty { null }

    /** Open Library lists dozens of subjects; the first few say the most. */
    private const val MAX_SUBJECTS = 8
}
