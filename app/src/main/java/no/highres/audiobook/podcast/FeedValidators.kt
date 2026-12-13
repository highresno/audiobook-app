package no.highres.audiobook.podcast

import android.content.Context
import androidx.core.content.edit

/**
 * The ETag and Last-Modified a feed host gave with the copy last read, per podcast. A refresh sends them back so
 * an unchanged feed answers "304 Not Modified" instead of being downloaded again. Kept with the feed's address:
 * after a feed moves, the old marks are not sent to the new host.
 */
class FeedValidators(context: Context) {
    data class Saved(val etag: String?, val lastModified: String?) {
        val isEmpty: Boolean get() = etag.isNullOrBlank() && lastModified.isNullOrBlank()
    }

    private val prefs = context.getSharedPreferences("feed_validators", Context.MODE_PRIVATE)

    fun get(podcastId: String, feedUrl: String): Saved? {
        if (prefs.getString("$podcastId.url", null) != feedUrl) return null
        return Saved(prefs.getString("$podcastId.etag", null), prefs.getString("$podcastId.modified", null))
            .takeUnless { it.isEmpty }
    }

    fun put(podcastId: String, feedUrl: String, saved: Saved?) {
        prefs.edit {
            if (saved == null || saved.isEmpty) {
                remove("$podcastId.url")
                remove("$podcastId.etag")
                remove("$podcastId.modified")
            } else {
                putString("$podcastId.url", feedUrl)
                putString("$podcastId.etag", saved.etag)
                putString("$podcastId.modified", saved.lastModified)
            }
        }
    }
}
