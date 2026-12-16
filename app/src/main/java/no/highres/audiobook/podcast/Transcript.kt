package no.highres.audiobook.podcast

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** A publisher's transcript (`podcast:transcript`): WebVTT, SRT, Podcast Index JSON, HTML or plain text. Pure. */
object Transcript {
    /** One line. Times are null for HTML and plain text, which can only be read, not followed. */
    data class Line(val startMs: Long?, val speaker: String?, val text: String)

    /** How good a transcript type is for following along; 0 for types the app can't read. */
    fun rank(type: String?): Int = when (type?.lowercase()?.substringBefore(';')?.trim()) {
        "text/vtt" -> 5
        "application/json" -> 4
        "application/x-subrip", "application/srt", "text/srt" -> 3
        "text/html" -> 2
        "text/plain" -> 1
        else -> 0
    }

    /** Reads [text], using [type] when known and the text's own look otherwise. */
    fun parse(text: String, type: String?): List<Line> {
        val body = text.removePrefix("").replace("\r\n", "\n").replace('\r', '\n')
        val head = body.trimStart()
        val kind = type?.lowercase()?.substringBefore(';')?.trim()
        return when {
            kind == "text/vtt" || head.startsWith("WEBVTT") -> cues(body)
            kind == "application/json" || head.startsWith("{") -> json(body)
            kind in SRT_TYPES || SRT_TIME.containsMatchIn(head.take(SNIFF)) -> cues(body)
            kind == "text/html" || head.startsWith("<") -> paragraphs(htmlToText(body))
            else -> paragraphs(body)
        }
    }

    /** Index of the line playing at [positionMs]: the last one that started at or before it, or -1. */
    fun lineAt(lines: List<Line>, positionMs: Long): Int {
        var found = -1
        lines.forEachIndexed { i, l ->
            val s = l.startMs ?: return@forEachIndexed
            if (s <= positionMs) found = i else return found
        }
        return found
    }

    // WebVTT and SRT: blocks with a "start --> end" line, then text lines until a blank line.
    private fun cues(body: String): List<Line> {
        val out = mutableListOf<Line>()
        body.split(Regex("\n\\s*\n")).forEach { block ->
            val lines = block.lines()
            val timeAt = lines.indexOfFirst { "-->" in it }
            if (timeAt < 0) return@forEach
            val start = time(lines[timeAt].substringBefore("-->").trim()) ?: return@forEach
            val raw = lines.drop(timeAt + 1).joinToString(" ").trim()
            if (raw.isEmpty()) return@forEach
            val speaker = VOICE.find(raw)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            val clean = raw.replace(TAG, "").replace(Regex("\\s+"), " ").trim()
            if (clean.isNotEmpty()) out += Line(start, speaker, decode(clean))
        }
        return merged(out)
    }

    // Podcast Index JSON: segments, often one word each, merged into sentences.
    private fun json(body: String): List<Line> {
        val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
        val segments = root["segments"] as? JsonArray ?: return emptyList()
        val words = segments.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val start =
                runCatching { o["startTime"]?.jsonPrimitive?.doubleOrNull }.getOrNull() ?: return@mapNotNull null
            val text = runCatching { o["body"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.trim()
            if (text.isNullOrEmpty()) return@mapNotNull null
            val speaker = runCatching {
                o["speaker"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()?.trim()?.ifEmpty { null }
            Line((start * 1000).toLong(), speaker, text)
        }
        return merged(words)
    }

    /**
     * Short pieces joined into readable lines: same speaker, until a sentence ends or the line gets long. The joined
     * line starts where its first piece starts, so tapping it still lands at the right place.
     */
    internal fun merged(pieces: List<Line>): List<Line> {
        val out = mutableListOf<Line>()
        var current: Line? = null
        for (p in pieces) {
            val c = current
            current = if (c == null || p.speaker != c.speaker || c.text.endsSentence() || c.text.length >= LONG_LINE) {
                c?.let { out += it }
                p
            } else {
                c.copy(text = c.text + " " + p.text)
            }
        }
        current?.let { out += it }
        return out
    }

    private fun String.endsSentence(): Boolean = trimEnd().lastOrNull()?.let { it in ".?!…" } == true

    private fun paragraphs(text: String): List<Line> =
        text.split(Regex("\n\\s*\n|\n")).map { it.trim() }.filter { it.isNotEmpty() }.map { Line(null, null, it) }

    private fun htmlToText(html: String): String = decode(
        html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), "")
            .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</h[1-6]>|</li>"), "\n")
            .replace(TAG, "")
    )

    private fun decode(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    /** "01:02:03.456", "02:03.456" or "01:02:03,456" (SRT) to milliseconds. */
    internal fun time(text: String): Long? {
        val parts = text.trim().substringBefore(' ').replace(',', '.').split(':')
        if (parts.size !in 2..3) return null
        val secs = parts.last().toDoubleOrNull() ?: return null
        val mins = parts[parts.size - 2].toLongOrNull() ?: return null
        val hours = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        return hours * 3_600_000 + mins * 60_000 + (secs * 1000).toLong()
    }

    private val TAG = Regex("<[^>]*>")
    private val VOICE = Regex("<v(?:\\.[^ >]*)?\\s+([^>]+)>")
    private val SRT_TIME = Regex("\\d{2}:\\d{2}:\\d{2},\\d{3}\\s*-->")
    private val SRT_TYPES = setOf("application/x-subrip", "application/srt", "text/srt")
    private const val SNIFF = 400
    private const val LONG_LINE = 220
}
