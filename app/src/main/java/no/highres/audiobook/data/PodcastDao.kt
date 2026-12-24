package no.highres.audiobook.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastDao {
    @Query(
        "SELECT p.*, (SELECT COUNT(*) FROM episodes e WHERE e.podcastId = p.id AND e.isNew = 1) AS newCount " +
            "FROM podcasts p ORDER BY p.sortOrder, COALESCE(p.customTitle, p.title) COLLATE NOCASE"
    )
    fun observeAll(): Flow<List<PodcastWithNew>>

    /** The place after the last podcast, for one followed now. */
    @Query("SELECT COALESCE(MAX(sortOrder) + 1, 0) FROM podcasts")
    suspend fun nextSortOrder(): Int

    @Query("UPDATE podcasts SET sortOrder = :sortOrder WHERE id = :id AND sortOrder != :sortOrder")
    suspend fun setSortOrder(id: String, sortOrder: Int)

    /** The Podcasts tab in the order [ids] gives, first to last. */
    @Transaction
    suspend fun setOrder(ids: List<String>) {
        ids.forEachIndexed { i, id -> setSortOrder(id, i) }
    }

    @Query("SELECT * FROM podcasts WHERE id = :id")
    fun observe(id: String): Flow<Podcast?>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    suspend fun get(id: String): Podcast?

    /** In the listener's own order, as the Podcasts tab and the car show them. */
    @Query("SELECT * FROM podcasts ORDER BY sortOrder, COALESCE(customTitle, title) COLLATE NOCASE")
    suspend fun all(): List<Podcast>

    /** Emits when anything that goes into library.json changes, but not on every feed refresh. */
    @Query(
        "SELECT id, feedUrl, customTitle, customAuthor, customImagePath, speed, skipSilence, voiceBoost, " +
            "introSkipSec, outroSkipSec, oldestFirst, mono, evenVolume, eqPreset, autoDownload, notifyNew, " +
            "sortOrder, ambience, ambienceVolume FROM podcasts ORDER BY id"
    )
    fun observeBackupKey(): Flow<List<PodcastBackupKey>>

    // ABORT, not REPLACE: replacing deletes the row first, and the cascade would wipe its episodes.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(podcast: Podcast)

    /** The publisher moved the feed: later refreshes read it from its new address. */
    @Query("UPDATE podcasts SET feedUrl = :feedUrl WHERE id = :id")
    suspend fun setFeedUrl(id: String, feedUrl: String)

    @Query(
        "UPDATE podcasts SET title = :title, author = :author, description = :description, imageUrl = :imageUrl, " +
            "lastRefreshedAt = :now WHERE id = :id"
    )
    suspend fun updateFromFeed(
        id: String,
        title: String,
        author: String,
        description: String,
        imageUrl: String?,
        now: Long
    )

    @Query(
        "UPDATE podcasts SET speed = :speed, skipSilence = :skipSilence, voiceBoost = :voiceBoost, mono = :mono, " +
            "evenVolume = :evenVolume, eqPreset = :eqPreset WHERE id = :id"
    )
    suspend fun saveAudio(
        id: String,
        speed: Float,
        skipSilence: Boolean,
        voiceBoost: Boolean,
        mono: Boolean,
        evenVolume: Boolean,
        eqPreset: Int
    )

    @Query("UPDATE podcasts SET ambience = :ambience, ambienceVolume = :volume WHERE id = :id")
    suspend fun setAmbience(id: String, ambience: String?, volume: Int)

    @Query("UPDATE podcasts SET autoDownload = :on WHERE id = :id")
    suspend fun setAutoDownload(id: String, on: Boolean)

    @Query("UPDATE podcasts SET notifyNew = :on WHERE id = :id")
    suspend fun setNotifyNew(id: String, on: Boolean)

    /** Episodes of one podcast, for choosing what to download automatically. */
    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId")
    suspend fun episodesOf(podcastId: String): List<Episode>

    @Query("UPDATE podcasts SET introSkipSec = :introSec, outroSkipSec = :outroSec WHERE id = :id")
    suspend fun setSkips(id: String, introSec: Int, outroSec: Int)

    @Query("UPDATE podcasts SET oldestFirst = :oldestFirst WHERE id = :id")
    suspend fun setOldestFirst(id: String, oldestFirst: Boolean)

    @Query("UPDATE podcasts SET customTitle = :title WHERE id = :id")
    suspend fun setCustomTitle(id: String, title: String?)

    @Query("UPDATE podcasts SET customAuthor = :author WHERE id = :id")
    suspend fun setCustomAuthor(id: String, author: String?)

    @Query("UPDATE podcasts SET customImagePath = :path WHERE id = :id")
    suspend fun setCustomImage(id: String, path: String?)

    @Query("UPDATE podcasts SET customImageDriveId = :driveId, customImageDrivePath = :path WHERE id = :id")
    suspend fun setCustomImageDrive(id: String, driveId: String?, path: String?)

    @Query("DELETE FROM podcasts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId ORDER BY publishedAt DESC")
    fun observeEpisodes(podcastId: String): Flow<List<Episode>>

    @Query("SELECT * FROM episodes WHERE id = :id")
    fun observeEpisode(id: String): Flow<Episode?>

    /** Favourite episodes of every podcast, the newest favourite first, with their podcast. */
    @Query(
        "SELECT e.*, COALESCE(NULLIF(TRIM(p.customTitle), ''), p.title) AS podcastTitle, " +
            "COALESCE(p.customImagePath, e.imageUrl, p.imageUrl) AS artwork " +
            "FROM episodes e JOIN podcasts p ON p.id = e.podcastId " +
            "WHERE e.favouritedAt IS NOT NULL ORDER BY e.favouritedAt DESC"
    )
    fun observeFavourites(): Flow<List<EpisodeWithPodcast>>

    @Query("UPDATE episodes SET favouritedAt = :at WHERE id = :id")
    suspend fun setFavourite(id: String, at: Long?)

    /** Emits when an episode becomes or stops being a favourite, for library.json. */
    @Query("SELECT id, favouritedAt FROM episodes WHERE favouritedAt IS NOT NULL ORDER BY id")
    fun observeFavouriteKey(): Flow<List<FavouriteKey>>

    /** Favourite episodes of one podcast, for library.json. */
    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND favouritedAt IS NOT NULL")
    suspend fun favouritesOf(podcastId: String): List<Episode>

    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun episode(id: String): Episode?

    /** Episodes with anything worth keeping in library.json: heard from, played or bookmarked (ADR 0005). */
    @Query(
        "SELECT * FROM episodes WHERE podcastId = :podcastId AND (played = 1 OR positionMs > 0 " +
            "OR id IN (SELECT episodeId FROM episode_bookmarks))"
    )
    suspend fun listenedOf(podcastId: String): List<Episode>

    /**
     * Emits when an episode is started, played or unplayed. The place itself isn't here, or every save while
     * listening would ask for a backup; a pause asks for one instead.
     */
    @Query("SELECT id, played, positionMs > 0 AS started FROM episodes WHERE played = 1 OR positionMs > 0 ORDER BY id")
    fun observeListenedKey(): Flow<List<ListenedKey>>

    /**
     * Puts back what library.json knew about an episode, unless it was already listened to here since.
     */
    @Query(
        "UPDATE episodes SET played = :played, positionMs = :positionMs, lastPlayedAt = :playedAt, isNew = 0 " +
            "WHERE id = :id AND played = 0 AND positionMs = 0 AND lastPlayedAt IS NULL"
    )
    suspend fun restoreListening(id: String, played: Boolean, positionMs: Long, playedAt: Long?)

    /** New episodes of every podcast, newest first, with their podcast. */
    @Query(
        "SELECT e.*, COALESCE(NULLIF(TRIM(p.customTitle), ''), p.title) AS podcastTitle, " +
            "COALESCE(p.customImagePath, e.imageUrl, p.imageUrl) AS artwork " +
            "FROM episodes e JOIN podcasts p ON p.id = e.podcastId " +
            "WHERE e.isNew = 1 AND e.played = 0 ORDER BY e.publishedAt DESC LIMIT :limit"
    )
    fun observeNewEpisodes(limit: Int): Flow<List<EpisodeWithPodcast>>

    /** The episode listened to last, if it is not played to the end, with its podcast. */
    @Query(
        "SELECT e.*, COALESCE(NULLIF(TRIM(p.customTitle), ''), p.title) AS podcastTitle, " +
            "COALESCE(p.customImagePath, e.imageUrl, p.imageUrl) AS artwork " +
            "FROM episodes e JOIN podcasts p ON p.id = e.podcastId " +
            "WHERE e.lastPlayedAt IS NOT NULL AND e.played = 0 AND e.positionMs > 0 " +
            "ORDER BY e.lastPlayedAt DESC LIMIT 1"
    )
    fun observeContinue(): Flow<EpisodeWithPodcast?>

    @Query("SELECT id FROM episodes WHERE podcastId = :podcastId")
    suspend fun episodeIds(podcastId: String): List<String>

    @Query("SELECT id, audioUrl FROM episodes WHERE podcastId = :podcastId")
    suspend fun episodeAddresses(podcastId: String): List<EpisodeAddress>

    /**
     * Episodes nothing depends on: never started, not played, not downloaded, not a favourite, not in Up next, no
     * bookmark.
     * Only these may go when they leave the feed.
     */
    @Query(
        "SELECT id FROM episodes WHERE podcastId = :podcastId AND download = 'NONE' AND played = 0 " +
            "AND positionMs = 0 AND lastPlayedAt IS NULL " +
            "AND favouritedAt IS NULL " +
            "AND id NOT IN (SELECT itemId FROM queue_items) " +
            "AND id NOT IN (SELECT episodeId FROM episode_bookmarks)"
    )
    suspend fun untouchedEpisodeIds(podcastId: String): List<String>

    @Query("DELETE FROM episodes WHERE id IN (:ids)")
    suspend fun deleteEpisodes(ids: List<String>)

    @Query("SELECT COUNT(*) FROM episodes WHERE podcastId = :podcastId")
    suspend fun episodeCount(podcastId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEpisodes(episodes: List<Episode>)

    /** The feed's chapters and transcript links, written only when they changed. */
    @Query(
        "UPDATE episodes SET chaptersUrl = :chaptersUrl, transcriptUrl = :transcriptUrl, " +
            "transcriptType = :transcriptType WHERE id = :id AND (chaptersUrl IS NOT :chaptersUrl " +
            "OR transcriptUrl IS NOT :transcriptUrl OR transcriptType IS NOT :transcriptType)"
    )
    suspend fun updateEpisodeLinks(id: String, chaptersUrl: String?, transcriptUrl: String?, transcriptType: String?)

    /** The feed's text about the episode, written only when it changed. */
    @Query("UPDATE episodes SET description = :description WHERE id = :id AND description != :description")
    suspend fun updateEpisodeDescription(id: String, description: String)

    /**
     * Keeps feed details fresh for episodes the phone already knows, without touching listening state. The feed's
     * length only fills in an unknown one: a length the player measured is truer than the feed's rounded guess.
     */
    @Query(
        "UPDATE episodes SET title = :title, audioUrl = :audioUrl, mimeType = :mimeType, publishedAt = :publishedAt, " +
            "imageUrl = :imageUrl, " +
            "durationMs = CASE WHEN durationMs <= 0 AND :durationMs > 0 THEN :durationMs ELSE durationMs END " +
            "WHERE id = :id AND (title IS NOT :title OR audioUrl IS NOT :audioUrl OR mimeType IS NOT :mimeType " +
            "OR publishedAt != :publishedAt OR imageUrl IS NOT :imageUrl OR (durationMs <= 0 AND :durationMs > 0))"
    )
    suspend fun updateEpisodeFromFeed(
        id: String,
        title: String,
        audioUrl: String,
        mimeType: String?,
        publishedAt: Long,
        imageUrl: String?,
        durationMs: Long
    )

    /**
     * A whole feed refresh in one go: rows that didn't change are left alone, and open lists re-read once
     * instead of once per episode.
     */
    @Transaction
    suspend fun applyFeedRefresh(known: List<Episode>, fresh: List<Episode>, gone: List<String> = emptyList()) {
        known.forEach {
            updateEpisodeFromFeed(it.id, it.title, it.audioUrl, it.mimeType, it.publishedAt, it.imageUrl, it.durationMs)
            updateEpisodeLinks(it.id, it.chaptersUrl, it.transcriptUrl, it.transcriptType)
            updateEpisodeDescription(it.id, it.description)
        }
        insertEpisodes(fresh)
        gone.chunked(DELETE_CHUNK).forEach { deleteEpisodes(it) }
    }

    /** The episode listened to most recently and not played to the end. */
    @Query("SELECT * FROM episodes WHERE lastPlayedAt IS NOT NULL AND played = 0 ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun lastPlayed(): Episode?

    /** Episodes listened to lately and not played to the end, newest first (Android Auto's Continue). */
    @Query(
        "SELECT * FROM episodes WHERE lastPlayedAt IS NOT NULL AND played = 0 ORDER BY lastPlayedAt DESC LIMIT :limit"
    )
    suspend fun recentlyPlayed(limit: Int): List<Episode>

    /** A podcast's oldest episodes not played yet, for one listened to oldest first (Android Auto). */
    @Query(
        "SELECT * FROM episodes WHERE podcastId = :podcastId AND played = 0 ORDER BY publishedAt ASC LIMIT :limit"
    )
    suspend fun nextEpisodes(podcastId: String, limit: Int): List<Episode>

    /** A podcast's newest episodes (Android Auto). */
    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId ORDER BY publishedAt DESC LIMIT :limit")
    suspend fun newestEpisodes(podcastId: String, limit: Int): List<Episode>

    /** Played stays as it is: only the player decides when listening again makes an episode unplayed. */
    @Query("UPDATE episodes SET positionMs = :positionMs, lastPlayedAt = :now, isNew = 0 WHERE id = :id")
    suspend fun savePosition(id: String, positionMs: Long, now: Long)

    @Query("UPDATE episodes SET pausedAt = :at WHERE id = :id")
    suspend fun setPausedAt(id: String, at: Long?)

    @Query("UPDATE episodes SET played = :played, isNew = 0 WHERE id = :id")
    suspend fun setPlayed(id: String, played: Boolean)

    /** Puts an episode back exactly as it was before it was marked played or unplayed, for Undo. */
    @Query("UPDATE episodes SET played = :played, positionMs = :positionMs, isNew = :isNew WHERE id = :id")
    suspend fun restorePlace(id: String, played: Boolean, positionMs: Long, isNew: Boolean)

    @Query("UPDATE episodes SET positionMs = :positionMs WHERE id = :id")
    suspend fun setPosition(id: String, positionMs: Long)

    @Query("UPDATE episodes SET durationMs = :durationMs WHERE id = :id")
    suspend fun setDuration(id: String, durationMs: Long)

    @Query("UPDATE episodes SET isNew = 0 WHERE podcastId = :podcastId AND isNew = 1")
    suspend fun clearNew(podcastId: String)

    @Query("UPDATE episodes SET isNew = 0 WHERE isNew = 1")
    suspend fun clearAllNew()

    @Query("UPDATE episodes SET isNew = 0 WHERE id = :id AND isNew = 1")
    suspend fun clearNewEpisode(id: String)

    @Query("UPDATE episodes SET isNew = 0 WHERE podcastId = :podcastId AND isNew = 1 AND publishedAt < :before")
    suspend fun clearNewBefore(podcastId: String, before: Long)

    @Query("UPDATE episodes SET download = :state, localPath = :localPath WHERE id = :id")
    suspend fun setDownload(id: String, state: DownloadState, localPath: String?)

    /** Queues a download, and remembers whether the app or the listener asked for it. */
    @Query(
        "UPDATE episodes SET download = 'QUEUED', localPath = NULL, autoDownloaded = :automatic, " +
            "downloadDeclined = 0 WHERE id = :id"
    )
    suspend fun queueDownload(id: String, automatic: Boolean)

    /** The listener took the download away: "Download new episodes" never fetches this episode again. */
    @Query("UPDATE episodes SET downloadDeclined = 1 WHERE id = :id")
    suspend fun declineDownload(id: String)

    /**
     * Moves a queued download to downloading in one step. Returns 0 when Remove download (NONE) or a finished
     * download got there first, so the worker stops instead of bringing it back.
     */
    @Query(
        "UPDATE episodes SET download = 'DOWNLOADING' WHERE id = :id AND download IN ('QUEUED', 'DOWNLOADING')"
    )
    suspend fun startDownload(id: String): Int

    /** Puts a failed try back in the queue, unless it was removed meanwhile. */
    @Query("UPDATE episodes SET download = 'QUEUED' WHERE id = :id AND download = 'DOWNLOADING'")
    suspend fun requeueDownload(id: String): Int

    /** Ends a download that gave up, unless it was removed or finished meanwhile. */
    @Query("UPDATE episodes SET download = 'NONE', localPath = NULL WHERE id = :id AND download = 'DOWNLOADING'")
    suspend fun abandonDownload(id: String): Int

    /**
     * Marks a finished download, unless Remove download (which sets NONE) got there first. Returns the rows
     * changed: 0 means the download was removed meanwhile and the file should go.
     */
    @Query("UPDATE episodes SET download = 'DONE', localPath = :localPath WHERE id = :id AND download != 'NONE'")
    suspend fun finishDownload(id: String, localPath: String): Int

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND localPath IS NOT NULL")
    suspend fun withLocalFiles(podcastId: String): List<Episode>

    @Query("SELECT * FROM episodes WHERE download = 'DONE' AND localPath IS NOT NULL")
    suspend fun downloaded(): List<Episode>

    @Query("SELECT * FROM episodes WHERE download = 'QUEUED' OR download = 'DOWNLOADING'")
    suspend fun pendingDownloads(): List<Episode>

    private companion object {
        /** Stays well under SQLite's limit on query arguments. */
        const val DELETE_CHUNK = 500
    }
}

/** A stored episode's id and audio address, for matching feed items (see EpisodeMatch). */
data class EpisodeAddress(val id: String, val audioUrl: String)

/** An episode with the podcast it belongs to, for lists that mix podcasts (Favourites, New episodes, Continue). */
data class EpisodeWithPodcast(
    @Embedded val episode: Episode,
    val podcastTitle: String,
    /** The listener's own podcast image first, then the episode's, then the feed's, as Up next shows it. */
    val artwork: String?
)

/** Which episodes were started or played; a change means library.json needs saving. */
data class ListenedKey(val id: String, val played: Boolean, val started: Boolean)

/** Which episodes are favourites and since when; a change means library.json needs saving. */
data class FavouriteKey(val id: String, val favouritedAt: Long)
