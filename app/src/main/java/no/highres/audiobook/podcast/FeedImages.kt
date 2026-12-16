package no.highres.audiobook.podcast

/**
 * Where a feed's image came from, best first. Feeds name their show and episode art in several ways; the one most
 * podcast hosts fill in reliably (iTunes, which Apple checks to be 1400-3000 px and square) wins.
 */
enum class ImageSource {
    ITUNES,
    PODCAST_IMAGE,
    PODCAST_IMAGES,
    RSS_IMAGE,
    MEDIA_THUMBNAIL,
    MEDIA_CONTENT,
    ATOM_LOGO,
    ATOM_ICON
}

/** Keeps the best image offered so far: the better [ImageSource] wins, and within one source the widest. */
class ImagePick {
    var url: String? = null
        private set
    private var source: ImageSource? = null
    private var width = 0

    fun offer(candidate: String?, from: ImageSource, widthPx: Int = 0) {
        val link = FeedImages.webUrl(candidate) ?: return
        val current = source
        val better = current == null ||
            from.ordinal < current.ordinal ||
            (from == current && widthPx > width)
        if (better) {
            url = link
            source = from
            width = widthPx
        }
    }
}

/** Reading the image tags of a feed. Pure, so it is unit tested. */
object FeedImages {
    /** Only web addresses: a feed must not point the app at files or content on the phone. */
    fun webUrl(url: String?): String? = url?.trim()?.takeIf { u ->
        u.startsWith("https://", ignoreCase = true) || u.startsWith("http://", ignoreCase = true)
    }

    /**
     * Whether a `podcast:image` can stand as cover art: a picture (not a video), square, and not marked only for
     * another use such as a social card or banner. No aspect ratio and no size means square, as the tag says.
     */
    fun isCover(type: String?, aspectRatio: String?, width: Int, height: Int, purpose: String?): Boolean {
        if (type != null && !type.startsWith("image/", ignoreCase = true)) return false
        val purposes = purpose?.lowercase()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()
        if (purposes.isNotEmpty() && "artwork" !in purposes) return false
        aspectRatio?.let { return isSquareRatio(it) }
        return width <= 0 || height <= 0 || width == height
    }

    private fun isSquareRatio(ratio: String): Boolean {
        val parts = ratio.split('/', ':').map { it.trim().toDoubleOrNull() }
        if (parts.size == 1) return parts[0] == 1.0
        val (w, h) = parts.getOrNull(0) to parts.getOrNull(1)
        return parts.size == 2 && w != null && h != null && h > 0 && w == h
    }

    /** The widest picture in a `podcast:images` srcset ("url 1500w, url 600w"), with its width. */
    fun widestInSrcset(srcset: String?): Pair<String, Int>? = srcset
        ?.split(',')
        ?.mapNotNull { part ->
            val bits = part.trim().split(Regex("\\s+"))
            val url = webUrl(bits.firstOrNull()) ?: return@mapNotNull null
            val width = bits.getOrNull(1)?.removeSuffix("w")?.toIntOrNull() ?: 0
            url to width
        }
        ?.maxByOrNull { it.second }

    /** The picture of the newest episode that has one: a show without its own image borrows it. */
    fun newestEpisodeImage(items: List<FeedItem>): String? =
        items.filter { it.imageUrl != null }.maxByOrNull { it.publishedAt }?.imageUrl

    /** Whether a `media:content` is a picture rather than the episode's sound. */
    fun isImage(type: String?, medium: String?): Boolean = medium.equals("image", ignoreCase = true) ||
        (medium == null && type?.startsWith("image/", ignoreCase = true) == true)

    /** Whether a `media:content` is playable: audio or video, or untyped (some feeds leave the type out). */
    fun isPlayable(type: String?, medium: String?): Boolean = when {
        medium != null -> medium.equals("audio", ignoreCase = true) || medium.equals("video", ignoreCase = true)
        type != null -> type.startsWith("audio/", ignoreCase = true) || type.startsWith("video/", ignoreCase = true)
        else -> true
    }
}
