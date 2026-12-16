package no.highres.audiobook.podcast

import java.io.ByteArrayInputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** What a podcast RSS feed says about itself. */
data class Feed(
    val title: String,
    val author: String,
    val description: String,
    val imageUrl: String?,
    val items: List<FeedItem>,
    /** The address the publisher moved the feed to (itunes:new-feed-url), if any. */
    val newFeedUrl: String? = null,
    /** False when the feed was cut off: its items are then not the whole list, so nothing is pruned from it. */
    val complete: Boolean = true
)

/** One playable item in a feed. Items without audio are left out. */
data class FeedItem(
    val guid: String,
    val title: String,
    val publishedAt: Long,
    val audioUrl: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val imageUrl: String?,
    /** Podcasting 2.0 `podcast:chapters` (JSON chapters). */
    val chaptersUrl: String? = null,
    /** The best `podcast:transcript` the item offers ([Transcript.rank]) and its type. */
    val transcriptUrl: String? = null,
    val transcriptType: String? = null
)

/** Reads RSS 2.0 podcast feeds with iTunes tags. Pure (JDK SAX only), so it is unit tested without a phone. */
object FeedParser {
    private const val ITUNES = "http://www.itunes.com/dtds/podcast-1.0.dtd"
    private const val MAX_DESCRIPTION = 600

    /** Null when the text is not an RSS feed with a channel. */
    fun parse(xml: String): Feed? = parse(xml.toByteArray(Charsets.UTF_8))

    /** Parses raw bytes, so the encoding the feed declares (for example ISO-8859-1) is honoured. */
    fun parse(raw: ByteArray): Feed? {
        // Feeds never need a DOCTYPE, and one with its own entities could make the parser expand text without end.
        val bytes = withoutDoctype(raw)
        val first = parseOnce(bytes)
        // Android's parser only knows UTF-8/16, ISO-8859-1 and ASCII. A feed in another declared encoding (often
        // windows-1252) is decoded here and parsed again as UTF-8.
        val (handler, ok) = if (!first.second && first.first.items.isEmpty()) {
            reencoded(bytes)?.let(::parseOnce) ?: first
        } else {
            first
        }
        // A feed cut off near the end still has useful items; only a feed without a channel is useless.
        if (!handler.sawChannel || (!ok && handler.items.isEmpty())) return null
        return Feed(
            title = handler.title.ifBlank { "Podcast" },
            author = handler.author,
            description = plainText(handler.description).take(MAX_DESCRIPTION),
            imageUrl = handler.imageUrl,
            items = handler.items.distinctBy { it.guid },
            newFeedUrl = handler.newFeedUrl,
            complete = ok
        )
    }

    /** The feed's bytes as UTF-8 with a UTF-8 declaration, or null when it declares no other known encoding. */
    internal fun reencoded(bytes: ByteArray): ByteArray? {
        val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val declared = Regex("""<\?xml[^>]*encoding\s*=\s*["']([A-Za-z0-9._-]+)["']""").find(head)
            ?.groupValues?.get(1) ?: return null
        if (declared.equals("UTF-8", ignoreCase = true)) return null
        val charset = runCatching { Charset.forName(declared) }.getOrNull() ?: return null
        val text = String(bytes, charset).replaceFirst(Regex("""encoding\s*=\s*["'][^"']+["']"""), "encoding=\"UTF-8\"")
        return text.toByteArray(Charsets.UTF_8)
    }

    /**
     * The feed without its `<!DOCTYPE …>` (and any `[…]` entity list in it). Only the start of the file is looked
     * at, where a DOCTYPE has to be. Byte offsets are found through ISO-8859-1, which keeps one char per byte.
     */
    fun withoutDoctype(bytes: ByteArray): ByteArray {
        val head = String(bytes, 0, minOf(bytes.size, DOCTYPE_SEARCH_BYTES), Charsets.ISO_8859_1)
        val start = head.indexOf("<!DOCTYPE", ignoreCase = true)
        if (start < 0) return bytes
        // The first element must come after the DOCTYPE; a "<!DOCTYPE" inside content is not one.
        val firstElement = Regex("<[A-Za-z]").find(head)?.range?.first ?: Int.MAX_VALUE
        if (firstElement < start) return bytes
        var i = start + "<!DOCTYPE".length
        var inSubset = false
        while (i < bytes.size) {
            when (bytes[i].toInt().toChar()) {
                '[' -> inSubset = true
                ']' -> inSubset = false
                '>' -> if (!inSubset) return bytes.copyOfRange(0, start) + bytes.copyOfRange(i + 1, bytes.size)
            }
            i++
        }
        return bytes
    }

    private const val DOCTYPE_SEARCH_BYTES = 4096

    private fun parseOnce(bytes: ByteArray): Pair<Handler, Boolean> {
        val handler = Handler()
        val ok = runCatching {
            val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            // Never fetch external entities or DTDs named by a feed.
            listOf(
                "http://xml.org/sax/features/external-general-entities" to false,
                "http://xml.org/sax/features/external-parameter-entities" to false,
                "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false
            ).forEach { (name, value) -> runCatching { factory.setFeature(name, value) } }
            val reader = factory.newSAXParser().xmlReader
            reader.contentHandler = handler
            reader.errorHandler = handler
            reader.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            // Whitespace before <?xml is a fatal error for SAX, and some feeds have it.
            val start = bytes.indexOfFirst { it.toInt().toChar() !in " \t\r\n" }
            if (start < 0) error("Empty feed")
            reader.parse(InputSource(ByteArrayInputStream(bytes, start, bytes.size - start)))
        }.isSuccess
        return handler to ok
    }

    private class Handler : DefaultHandler() {
        var sawChannel = false
        var title = ""
        var author = ""
        var description = ""
        var imageUrl: String? = null
        var newFeedUrl: String? = null
        val items = mutableListOf<FeedItem>()

        private val text = StringBuilder()
        private val path = ArrayDeque<String>()
        private var item: ItemBuilder? = null

        override fun startElement(uri: String?, localName: String?, qName: String?, attrs: Attributes) {
            val name = name(uri, localName, qName)
            path.addLast(name)
            text.setLength(0)
            when (name) {
                "channel" -> sawChannel = true

                "item" -> item = ItemBuilder()

                "itunes:image" -> attrs.value("href")?.let { href ->
                    val i = item
                    // The channel's iTunes image wins over the plain RSS <image>.
                    if (i != null) i.image = href else imageUrl = href
                }

                "podcast:chapters" -> item?.let { i -> webUrl(attrs.value("url"))?.let { i.chaptersUrl = it } }

                "podcast:transcript" -> item?.let { i ->
                    val url = webUrl(attrs.value("url"))
                    val type = attrs.value("type")
                    if (url != null && Transcript.rank(type) > Transcript.rank(i.transcriptType)) {
                        i.transcriptUrl = url
                        i.transcriptType = type
                    }
                }

                "enclosure" -> item?.let { i ->
                    // Only web addresses: a feed must not point the player at files or content on the phone.
                    val url = attrs.value("url")?.trim()?.takeIf { u ->
                        u.startsWith("https://", ignoreCase = true) || u.startsWith("http://", ignoreCase = true)
                    }
                    val type = attrs.value("type")
                    // Prefer an audio enclosure when an item has several.
                    if (url != null && (i.audioUrl == null || type?.startsWith("audio") == true)) {
                        i.audioUrl = url
                        i.mimeType = type
                        i.size = attrs.value("length")?.trim()?.toLongOrNull() ?: 0
                    }
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val name = name(uri, localName, qName)
            val value = text.toString().trim()
            val parent = path.elementAtOrNull(path.size - 2)
            val i = item
            when {
                name == "item" && i != null -> {
                    i.build()?.let { items += it }
                    item = null
                }

                i != null && parent == "item" -> when (name) {
                    "title" -> if (i.title.isBlank()) i.title = value
                    "itunes:title" -> if (value.isNotBlank()) i.itunesTitle = value
                    "guid" -> i.guid = value
                    "pubDate", "dc:date" -> if (i.published == 0L) i.published = parseDate(value)
                    "itunes:duration" -> i.duration = parseDuration(value)
                }

                parent == "channel" -> when (name) {
                    "title" -> if (title.isBlank()) title = value
                    "itunes:author" -> author = value
                    "author", "managingEditor" -> if (author.isBlank()) author = value
                    "description" -> if (description.isBlank()) description = value
                    "itunes:summary" -> if (description.isBlank()) description = value
                    "itunes:new-feed-url" -> if (value.isNotBlank()) newFeedUrl = value
                }

                name == "url" && parent == "image" && path.elementAtOrNull(path.size - 3) == "channel" ->
                    if (imageUrl == null && value.isNotBlank()) imageUrl = value
            }
            path.removeLastOrNull()
            text.setLength(0)
        }

        private fun name(uri: String?, localName: String?, qName: String?): String {
            val local = localName?.ifEmpty { null } ?: qName?.substringAfter(':').orEmpty()
            return when (uri) {
                ITUNES -> "itunes:$local"

                "http://purl.org/dc/elements/1.1/" -> "dc:$local"

                null, "" -> qName?.takeIf {
                    it.startsWith("itunes:") || it.startsWith("dc:") || it.startsWith("podcast:")
                } ?: local

                else -> when {
                    uri.contains("itunes", ignoreCase = true) -> "itunes:$local"

                    // Podcasting 2.0: "https://podcastindex.org/namespace/1.0", or the GitHub address some feeds use.
                    uri.contains("podcastindex", ignoreCase = true) -> "podcast:$local"

                    // A feed that declares a default namespace on <rss> (RSS 0.9/1.0/2.0 variants): its own
                    // unprefixed elements are the plain RSS ones.
                    qName != null && !qName.contains(':') -> local

                    else -> "x:$local"
                }
            }
        }

        /** Only web addresses: a feed must not point the app at files or content on the phone. */
        private fun webUrl(url: String?): String? = url?.trim()?.takeIf { u ->
            u.startsWith("https://", ignoreCase = true) || u.startsWith("http://", ignoreCase = true)
        }

        private fun Attributes.value(name: String): String? =
            (getValue("", name) ?: getValue(name))?.trim()?.ifEmpty { null }
    }

    private class ItemBuilder {
        var title = ""
        var itunesTitle: String? = null
        var guid = ""
        var published = 0L
        var duration = 0L
        var audioUrl: String? = null
        var mimeType: String? = null
        var size = 0L
        var image: String? = null
        var chaptersUrl: String? = null
        var transcriptUrl: String? = null
        var transcriptType: String? = null

        fun build(): FeedItem? {
            val url = audioUrl ?: return null
            val shown = title.ifBlank { itunesTitle.orEmpty() }.ifBlank { return null }
            return FeedItem(
                // No guid: the audio link without its query, since hosts add tracking values that change on
                // every fetch and would make the same episode look new each time.
                guid = guid.ifBlank { url.substringBefore('?') },
                title = plainText(shown),
                publishedAt = published,
                audioUrl = url,
                mimeType = mimeType,
                sizeBytes = size,
                durationMs = duration,
                imageUrl = image,
                chaptersUrl = chaptersUrl,
                transcriptUrl = transcriptUrl,
                transcriptType = transcriptType
            )
        }
    }

    /** "1:02:03", "62:03", "3723", "3723.5" → milliseconds. 0 when unknown. */
    fun parseDuration(text: String): Long {
        val t = text.trim()
        if (t.isEmpty()) return 0
        val parts = t.split(':')
        if (parts.size > 3) return 0
        var seconds = 0.0
        for (p in parts) {
            val v = p.trim().toDoubleOrNull() ?: return 0
            if (v < 0) return 0
            seconds = seconds * 60 + v
        }
        return (seconds * 1000).toLong()
    }

    private val DATE_PATTERNS = listOf(
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss z",
        "EEE, d MMM yyyy HH:mm Z",
        "EEE, d MMM yyyy HH:mm z",
        "d MMM yyyy HH:mm:ss Z",
        "d MMM yyyy HH:mm:ss z",
        "EEE, d MMM yyyy",
        "d MMM yyyy"
    )

    /** RFC 822 dates as feeds really write them, plus ISO 8601. 0 when unreadable. */
    fun parseDate(text: String): Long {
        val t = text.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return 0
        runCatching { return OffsetDateTime.parse(t).toInstant().toEpochMilli() }
        // Some feeds use full day or month names, or "UT"; normalise what SimpleDateFormat dislikes.
        val cleaned = t.replace(Regex(" (UT)$"), " GMT")
        for (pattern in DATE_PATTERNS) {
            val f = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = true
                timeZone = TimeZone.getTimeZone("GMT")
            }
            val pos = ParsePosition(0)
            val d = f.parse(cleaned, pos)
            if (d != null && pos.index > 0) return d.time
        }
        return 0
    }

    /** Strips tags and decodes the few entities that survive CDATA in titles and descriptions. */
    fun plainText(html: String): String = html
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        // Last, so "&amp;lt;" (a literal "&lt;" in the text) becomes "&lt;" and is not decoded twice into a tag.
        .replace("&amp;", "&")
        .replace(Regex("\\s+"), " ")
        .trim()
}
