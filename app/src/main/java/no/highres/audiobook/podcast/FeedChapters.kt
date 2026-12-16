package no.highres.audiobook.podcast

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import no.highres.audiobook.data.Chapter

/** Podcasting 2.0 JSON chapters (`podcast:chapters`). Pure, so it is unit tested without a phone. */
object FeedChapters {
    /** One chapter as the feed gives it. [endMs] is null when the feed leaves it to the next chapter. */
    data class Entry(val startMs: Long, val endMs: Long?, val title: String, val imageUrl: String?)

    /** A chapter for the player, with its image. */
    data class Shown(val chapter: Chapter, val imageUrl: String?)

    private val json = Json { ignoreUnknownKeys = true }

    /** The chapters in time order. Chapters marked `"toc": false` are left out. Empty when the text is not chapters. */
    fun parse(text: String): List<Entry> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val list = root["chapters"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val start = o.number("startTime") ?: return@mapNotNull null
            if (o["toc"]?.jsonPrimitive?.booleanOrNull == false) return@mapNotNull null
            Entry(
                startMs = (start * 1000).toLong().coerceAtLeast(0),
                endMs = o.number("endTime")?.let { (it * 1000).toLong() },
                title = o.text("title").orEmpty(),
                imageUrl = o.text("img")?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            )
        }.sortedBy { it.startMs }
    }

    /**
     * Chapters for the episode [episodeId]. Each ends where the next starts (or at its own end time when earlier);
     * the last ends at [totalMs], the episode's length, or one second after its start while the length is unknown.
     * Untitled chapters are named "Chapter N" by [untitled].
     */
    fun toChapters(entries: List<Entry>, episodeId: String, totalMs: Long, untitled: (Int) -> String): List<Shown> =
        entries.mapIndexed { i, e ->
            val next = entries.getOrNull(i + 1)?.startMs
            val limit = next ?: totalMs.takeIf { it > e.startMs } ?: (e.startMs + 1_000)
            val end = e.endMs?.takeIf { it in (e.startMs + 1)..limit } ?: limit
            Shown(
                Chapter(
                    bookId = episodeId,
                    index = i,
                    title = e.title.ifBlank { untitled(i + 1) },
                    startMs = e.startMs,
                    endMs = end,
                    fileIndex = 0
                ),
                e.imageUrl
            )
        }

    private fun JsonObject.number(key: String): Double? = this[key]?.let {
        runCatching { it.jsonPrimitive.doubleOrNull ?: it.jsonPrimitive.contentOrNull?.toDoubleOrNull() }.getOrNull()
    }

    private fun JsonObject.text(key: String): String? =
        this[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.trim()?.ifEmpty { null }
}
