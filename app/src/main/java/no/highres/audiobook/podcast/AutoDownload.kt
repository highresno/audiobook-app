package no.highres.audiobook.podcast

import no.highres.audiobook.data.DownloadState

/**
 * "Download new episodes": which episodes of a podcast to fetch so the next few unplayed ones are on the phone, and
 * which of the app's own earlier downloads to let go, so they never pile up.
 */
object AutoDownload {
    /** Unplayed episodes kept downloaded per podcast. */
    const val KEEP = 3

    data class Candidate(
        val id: String,
        val played: Boolean,
        val publishedAt: Long,
        val download: DownloadState,
        /** The app downloaded it by itself. A download the listener asked for is never taken away. */
        val automatic: Boolean = false,
        /** The listener removed or cancelled its download before. */
        val declined: Boolean = false,
        /** Something the listener still wants it for: it was started, is a favourite, in Up next or in the player. */
        val wanted: Boolean = false
    )

    data class Plan(val download: List<String>, val remove: List<String>)

    /**
     * The next [keep] unplayed episodes in the podcast's own order (newest first, or oldest first for a series) are
     * downloaded, except those the listener declined, which still count: removing one never pulls in another.
     * Automatic downloads that fell outside those and that nothing depends on are removed; they stream instead.
     */
    fun plan(episodes: List<Candidate>, oldestFirst: Boolean, keep: Int = KEEP): Plan {
        val unplayed = episodes.filter { !it.played }
        val ordered = if (oldestFirst) {
            unplayed.sortedBy { it.publishedAt }
        } else {
            unplayed.sortedByDescending { it.publishedAt }
        }
        val next = ordered.take(keep)
        return Plan(
            download = next.filter { it.download == DownloadState.NONE && !it.declined }.map { it.id },
            remove = ordered.drop(keep)
                .filter { it.automatic && it.download != DownloadState.NONE && !it.wanted }
                .map { it.id }
        )
    }
}
