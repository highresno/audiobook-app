package no.highres.audiobook.podcast

import java.security.MessageDigest

/** Ids and pasted links for podcasts. Pure, so it is unit tested. */
object PodcastIds {
    const val EPISODE_PREFIX = "ep_"

    /** Stable id from the feed address, so following the same feed twice finds the same podcast. */
    fun podcastId(feedUrl: String) = "pod_" + sha1(feedUrl.trim()).take(16)

    /**
     * The same feed whatever its spelling: http or https, a trailing slash, the host's capitals. A podcast followed
     * at its old address and later moved (itunes:new-feed-url) is found again by its current address this way.
     */
    fun feedKey(feedUrl: String): String {
        val t = feedUrl.trim().replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        val host = t.substringBefore('/')
        val rest = t.substring(host.length)
        return host.lowercase() + rest.trimEnd('/')
    }

    fun episodeId(podcastId: String, guid: String) = EPISODE_PREFIX + sha1("$podcastId|$guid").take(20)

    /**
     * The new address of a feed that says it moved ([newFeedUrl], from itunes:new-feed-url), or null when it didn't
     * move or the new address isn't a usable http(s) link.
     */
    fun movedFeed(current: String, newFeedUrl: String?): String? {
        val moved = newFeedUrl?.let(::normaliseUrl) ?: return null
        if (!moved.startsWith("https://") && !moved.startsWith("http://")) return null
        return moved.takeIf { it != current }
    }

    /** Accepts what people paste: "feed://", "itpc://", "pcast://" or no scheme at all. Null if hopeless. */
    fun normaliseUrl(link: String): String? {
        val t = link.trim()
        if (t.isEmpty() || t.contains(' ')) return null
        val fixed = when {
            t.startsWith("http://", true) || t.startsWith("https://", true) -> t

            t.startsWith("feed:https://", true) -> t.substringAfter("feed:")

            t.startsWith("feed:http://", true) -> t.substringAfter("feed:")

            Regex("^(feed|itpc|pcast|podcast)://", RegexOption.IGNORE_CASE).containsMatchIn(t) ->
                "https://" + t.substringAfter("://")

            t.contains("://") -> return null

            else -> "https://$t"
        }
        return fixed.takeIf { it.substringAfter("://").contains('.') }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
