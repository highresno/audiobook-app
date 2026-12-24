package no.highres.audiobook.podcast

import androidx.room.withTransaction
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.EpisodeBookmark
import no.highres.audiobook.drive.SnapshotEpisode

/** Puts the places, played marks and bookmarks from library.json back on a podcast's episodes (ADR 0005). */
object ListeningRestore {
    /**
     * Each backed-up episode that is now a stored episode of [podcastId], with that episode's id. By guid first, then
     * by audio address. Episodes no longer in the feed are left out.
     */
    fun match(
        podcastId: String,
        episodes: List<SnapshotEpisode>,
        stored: List<EpisodeMatch.Stored>
    ): Map<String, SnapshotEpisode> {
        val ids = stored.map { it.id }.toSet()
        val byAddress = stored.groupBy { EpisodeMatch.addressKey(it.audioUrl) }
        val out = mutableMapOf<String, SnapshotEpisode>()
        for (e in episodes) {
            val id = EpisodeMatch.find(podcastId, e.guid, e.audioUrl, ids, byAddress) ?: continue
            // Two entries for one episode: the one listened to last counts.
            val other = out[id]
            if (other == null || (e.playedAt ?: 0) > (other.playedAt ?: 0)) out[id] = e
        }
        return out
    }

    suspend fun apply(
        db: AppDatabase,
        podcastId: String,
        episodes: List<SnapshotEpisode>,
        stored: List<EpisodeMatch.Stored>
    ) = db.withTransaction {
        for ((id, e) in match(podcastId, episodes, stored)) {
            db.podcasts().restoreListening(id, e.played, e.positionMs.coerceAtLeast(0), e.playedAt)
            val known = db.episodeBookmarks().of(id).map { it.positionMs to it.createdAt }.toSet()
            e.bookmarks.filter { (it.positionMs to it.createdAt) !in known }.forEach {
                db.episodeBookmarks().insert(
                    EpisodeBookmark(
                        episodeId = id,
                        positionMs = it.positionMs.coerceAtLeast(0),
                        note = it.note,
                        createdAt = it.createdAt
                    )
                )
            }
        }
    }
}
