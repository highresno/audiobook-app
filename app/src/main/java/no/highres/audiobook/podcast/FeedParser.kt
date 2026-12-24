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
    val transcriptType: String? = null,
    /** The start of what the feed says about the episode, as plain text. */
    val description: String = ""
)

/**
 * Reads podcast feeds: RSS 2.0 (and 0.9x) with iTunes, Podcasting 2.0 and Media RSS tags, and Atom feeds. Pure (JDK
 * SAX only), so it is unit tested without a phone.
 */
object FeedParser {
    private const val ITUNES = "http://www.itunes.com/dtds/podcast-1.0.dtd"
    private const val ATOM = "http://www.w3.org/2005/Atom"
    private const val MEDIA = "http://search.yahoo.com/mrss/"
    private const val MAX_DESCRIPTION = 600

    /** Enough to choose an episode by; kept short, as every list of episodes carries it. */
    private const val MAX_EPISODE_DESCRIPTION = 400

    /** Null when the text is not a feed: an RSS channel or an Atom feed. */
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
            imageUrl = handler.image.url,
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

    /** Show notes can be very long; only their start is ever used, so only that is cleaned of tags. */
    private const val MAX_RAW_DESCRIPTION = 4000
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

        /** True for an Atom feed, where episodes are <entry> elements. */
        var atom = false
        var title = ""
        var author = ""
        var description = ""
        val image = ImagePick()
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

                // An Atom feed: <feed> at the top, one <entry> per episode.
                "feed" -> if (path.size == 1) {
                    sawChannel = true
                    atom = true
                }

                "item" -> item = ItemBuilder()

                "entry" -> if (atom) item = ItemBuilder()

                "itunes:image" -> imageFor().offer(attrs.value("href"), ImageSource.ITUNES)

                "podcast:image" -> {
                    val width = attrs.value("width")?.toIntOrNull() ?: 0
                    val height = attrs.value("height")?.toIntOrNull() ?: 0
                    val cover = FeedImages.isCover(
                        attrs.value("type"),
                        attrs.value("aspect-ratio"),
                        width,
                        height,
                        attrs.value("purpose")
                    )
                    if (cover) imageFor().offer(attrs.value("href"), ImageSource.PODCAST_IMAGE, width)
                }

                "podcast:images" -> FeedImages.widestInSrcset(attrs.value("srcset"))?.let { (url, width) ->
                    imageFor().offer(url, ImageSource.PODCAST_IMAGES, width)
                }

                "media:thumbnail" -> imageFor().offer(
                    attrs.value("url"),
                    ImageSource.MEDIA_THUMBNAIL,
                    attrs.value("width")?.toIntOrNull() ?: 0
                )

                "media:content" -> mediaContent(attrs)

                "podcast:chapters" -> item?.let { i -> webUrl(attrs.value("url"))?.let { i.chaptersUrl = it } }

                "podcast:transcript" -> item?.let { i ->
                    val url = webUrl(attrs.value("url"))
                    val type = attrs.value("type")
                    if (url != null && Transcript.rank(type) > Transcript.rank(i.transcriptType)) {
                        i.transcriptUrl = url
                        i.transcriptType = type
                    }
                }

                "enclosure" -> enclosure(attrs.value("url"), attrs.value("type"), attrs.value("length"))

                // Atom's enclosure, in an Atom entry or (as atom:link) in an RSS item.
                "link", "atom:link" -> if (attrs.value("rel").equals("enclosure", ignoreCase = true)) {
                    enclosure(attrs.value("href"), attrs.value("type"), attrs.value("length"))
                }
            }
        }

        /** The image being collected: the current episode's, or the show's outside an episode. */
        private fun imageFor(): ImagePick = item?.image ?: image

        private fun enclosure(link: String?, type: String?, length: String?) {
            val i = item ?: return
            // Only web addresses: a feed must not point the player at files or content on the phone.
            val url = webUrl(link) ?: return
            // Prefer an audio enclosure when an item has several.
            if (i.audioUrl == null || type?.startsWith("audio") == true) {
                i.audioUrl = url
                i.mimeType = type
                i.size = length?.trim()?.toLongOrNull() ?: 0
            }
        }

        /** Media RSS: either a picture of the show or episode, or the episode's sound when it has no enclosure. */
        private fun mediaContent(attrs: Attributes) {
            val type = attrs.value("type")
            val medium = attrs.value("medium")
            val url = attrs.value("url")
            if (FeedImages.isImage(type, medium)) {
                imageFor().offer(url, ImageSource.MEDIA_CONTENT, attrs.value("width")?.toIntOrNull() ?: 0)
                return
            }
            val i = item ?: return
            val link = webUrl(url) ?: return
            if (i.mediaUrl != null || !FeedImages.isPlayable(type, medium)) return
            i.mediaUrl = link
            i.mediaType = type
            i.mediaSize = attrs.value("fileSize")?.toLongOrNull() ?: 0
            i.mediaDurationMs = (attrs.value("duration")?.toDoubleOrNull() ?: 0.0).times(1000).toLong()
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
                (name == "item" || (atom && name == "entry")) && i != null -> {
                    i.build()?.let { items += it }
                    item = null
                }

                i != null && (parent == "item" || (atom && parent == "entry")) -> when (name) {
                    "title" -> if (i.title.isBlank()) i.title = value

                    "itunes:title" -> if (value.isNotBlank()) i.itunesTitle = value

                    "guid" -> i.guid = value

                    "id" -> if (atom) i.guid = value

                    "pubDate", "dc:date", "published" -> if (i.published == 0L) i.published = parseDate(value)

                    "updated" -> if (atom) i.updated = parseDate(value)

                    "itunes:duration" -> i.duration = parseDuration(value)

                    "description", "itunes:summary" -> i.offerDescription(value)

                    // Often the full show notes: used only when nothing shorter is there.
                    "content:encoded", "summary", "content" -> if (i.notes.isBlank()) i.notes = value
                }

                parent == "channel" || (atom && parent == "feed") -> when (name) {
                    "title" -> if (title.isBlank()) title = value
                    "itunes:author" -> author = value
                    "author", "managingEditor" -> if (author.isBlank()) author = value
                    "description", "subtitle" -> if (description.isBlank()) description = value
                    "itunes:summary" -> if (description.isBlank()) description = value
                    "itunes:new-feed-url" -> if (value.isNotBlank()) newFeedUrl = value
                    "logo" -> if (atom) image.offer(value, ImageSource.ATOM_LOGO)
                    "icon" -> if (atom) image.offer(value, ImageSource.ATOM_ICON)
                }

                // Atom names its author in <author><name>.
                atom && i == null && name == "name" && parent == "author" -> if (author.isBlank()) author = value

                name == "url" && parent == "image" && path.elementAtOrNull(path.size - 3) == "channel" ->
                    image.offer(value, ImageSource.RSS_IMAGE)
            }
            path.removeLastOrNull()
            text.setLength(0)
        }

        private fun name(uri: String?, localName: String?, qName: String?): String {
            val local = localName?.ifEmpty { null } ?: qName?.substringAfter(':').orEmpty()
            return when (uri) {
                ITUNES -> "itunes:$local"

                "http://purl.org/dc/elements/1.1/" -> "dc:$local"

                "http://purl.org/rss/1.0/modules/content/" -> "content:$local"

                MEDIA -> "media:$local"

                // Atom's own elements keep their plain names in an Atom feed; inside RSS they are atom:link and so on.
                ATOM -> if (qName?.contains(':') == true) "atom:$local" else local

                null, "" -> qName?.takeIf {
                    it.startsWith("itunes:") ||
                        it.startsWith("dc:") ||
                        it.startsWith("podcast:") ||
                        it.startsWith("media:")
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

        private fun webUrl(url: String?): String? = FeedImages.webUrl(url)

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
        val image = ImagePick()
        var updated = 0L

        /** A Media RSS `media:content` sound, used when the item has no enclosure. */
        var mediaUrl: String? = null
        var mediaType: String? = null
        var mediaSize = 0L
        var mediaDurationMs = 0L
        var chaptersUrl: String? = null
        var transcriptUrl: String? = null
        var transcriptType: String? = null
        var description = ""
        var notes = ""

        /** The first text that says something; some feeds leave one of the tags empty. */
        fun offerDescription(text: String) {
            if (description.isBlank()) description = text
        }

        fun build(): FeedItem? {
            val fromMedia = audioUrl == null
            val url = audioUrl ?: mediaUrl ?: return null
            val shown = title.ifBlank { itunesTitle.orEmpty() }.ifBlank { return null }
            return FeedItem(
                // No guid: the audio link without its query, since hosts add tracking values that change on
                // every fetch and would make the same episode look new each time.
                guid = guid.ifBlank { url.substringBefore('?') },
                title = plainText(shown),
                publishedAt = published.takeIf { it != 0L } ?: updated,
                audioUrl = url,
                mimeType = if (fromMedia) mediaType else mimeType,
                sizeBytes = if (fromMedia) mediaSize else size,
                durationMs = duration.takeIf { it != 0L } ?: mediaDurationMs,
                imageUrl = image.url,
                chaptersUrl = chaptersUrl,
                transcriptUrl = transcriptUrl,
                transcriptType = transcriptType,
                description = shortened(plainText(startOf(description.ifBlank { notes })))
            )
        }
    }

    /** The first part of long show notes, never ending inside a tag. */
    private fun startOf(html: String): String =
        if (html.length <= MAX_RAW_DESCRIPTION) html else html.take(MAX_RAW_DESCRIPTION).replace(Regex("<[^>]*$"), "")

    /** Cut at a word, with an ellipsis, when longer than [MAX_EPISODE_DESCRIPTION]. */
    private fun shortened(text: String): String = if (text.length <= MAX_EPISODE_DESCRIPTION) {
        text
    } else {
        text.take(MAX_EPISODE_DESCRIPTION).substringBeforeLast(' ').trimEnd(',', '.', ' ') + "…"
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
