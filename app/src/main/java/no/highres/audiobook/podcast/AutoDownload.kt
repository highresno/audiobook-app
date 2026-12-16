package no.highres.audiobook.podcast

import no.highres.audiobook.data.DownloadState

/** "Download new episodes": which episodes of a podcast to fetch so the next few unplayed ones are on the phone. */
object AutoDownload {
    /** Unplayed episodes kept downloaded per podcast. */
    const val KEEP = 3

    data class Candidate(val id: String, val played: Boolean, val publishedAt: Long, val download: DownloadState)

    /**
     * The next [keep] unplayed episodes in the podcast's own order (newest first, or oldest first for a series),
     * minus those already downloaded or on their way.
     */
    fun toDownload(episodes: List<Candidate>, oldestFirst: Boolean, keep: Int = KEEP): List<String> {
        val unplayed = episodes.filter { !it.played }
        val ordered = if (oldestFirst) {
            unplayed.sortedBy { it.publishedAt }
        } else {
            unplayed.sortedByDescending { it.publishedAt }
        }
        return ordered.take(keep).filter { it.download == DownloadState.NONE }.map { it.id }
    }
}
