package no.highres.audiobook.podcast

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import no.highres.audiobook.auto.CoverProvider
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.ImageShrink
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.drive.Removals
import no.highres.audiobook.drive.SnapshotRemoval
import no.highres.audiobook.net.Http
import no.highres.audiobook.net.MAX_FEED_BYTES
import no.highres.audiobook.net.TooLargeException
import no.highres.audiobook.net.await
import no.highres.audiobook.net.bytesCapped
import okhttp3.OkHttpClient
import okhttp3.Request

/** Why adding a feed failed, so the message can say what to do. */
enum class FeedProblem { NOT_A_FEED, NETWORK }

class FeedException(val problem: FeedProblem, cause: Throwable? = null) : IOException(problem.name, cause)

/** A fetched feed that is not followed yet, shown before Follow. */
data class FeedPreview(
    val feedUrl: String,
    val feed: Feed,
    /** The host's version marks for this copy, so the next refresh can ask "changed since?". */
    val validators: FeedValidators.Saved? = null
)

/**
 * Following podcasts: search, fetch and refresh feeds, follow and unsubscribe, names and images, and manual
 * episode downloads. Episodes stream unless downloaded, and never go to Drive.
 */
class Podcasts(
    private val context: Context,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
    /** The item in the player, whose file must stay. */
    private val loadedItemId: () -> String? = { null }
) {
    private val dao = db.podcasts()
    val http: OkHttpClient = Http.base.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    val search = PodcastSearch(http)

    /** Feed chapters and transcripts, fetched once and kept on the phone. */
    val extras = EpisodeExtras(context, http)
    private val refreshLock = Mutex()
    private val validators = FeedValidators(context)
    val pendingFavourites = PendingFavourites(context)
    val pendingListening = PendingListening(context)
    private var lastRefreshAllAt = 0L

    /** Fetches and reads a feed. Throws [FeedException]. [findCover] fills in a show image the feed lacks. */
    suspend fun fetch(link: String, findCover: Boolean = true): FeedPreview {
        val preview = fetchFeed(link, null) ?: throw FeedException(FeedProblem.NETWORK)
        if (!findCover || preview.feed.imageUrl != null) return preview
        // No show image in the feed: the newest episode's picture, else the same podcast's art in Apple's catalogue.
        val cover = FeedImages.newestEpisodeImage(preview.feed.items) ?: catalogueCover(preview)
        return preview.copy(feed = preview.feed.copy(imageUrl = cover))
    }

    /** The podcast's artwork from the iTunes catalogue, when a search finds the same feed or title. */
    private suspend fun catalogueCover(preview: FeedPreview): String? {
        val f = preview.feed
        val hits = runCatching { search.search(f.title) }.getOrNull() ?: return null
        return PodcastSearch.coverFor(hits, preview.feedUrl, f.title, f.author)
    }

    /**
     * Fetches a feed, asking the host to answer "not changed" (304) when it still has the version described by
     * [known]. Returns null for such an answer. Most feeds are 1-5 MB, fetched four times a day for each podcast.
     */
    private suspend fun fetchFeed(link: String, known: FeedValidators.Saved?): FeedPreview? =
        withContext(Dispatchers.IO) {
            val url = PodcastIds.normaliseUrl(link) ?: throw FeedException(FeedProblem.NOT_A_FEED)
            val request = runCatching {
                Request.Builder().url(url).header("User-Agent", USER_AGENT)
                    .apply {
                        known?.etag?.let { header("If-None-Match", it) }
                        known?.lastModified?.let { header("If-Modified-Since", it) }
                    }
                    .build()
            }.getOrElse { throw FeedException(FeedProblem.NOT_A_FEED, it) }
            var fresh: FeedValidators.Saved? = null
            val bytes = try {
                // One dead host can't hold a refresh for minutes. Only feeds get this limit, not episode downloads.
                val call = http.newCall(request).apply { timeout().timeout(FEED_CALL_TIMEOUT_SEC, TimeUnit.SECONDS) }
                call.await().use { r ->
                    if (r.code == 304 && known != null) return@withContext null
                    if (r.code == 404 || r.code == 410) throw FeedException(FeedProblem.NOT_A_FEED)
                    if (!r.isSuccessful) throw FeedException(FeedProblem.NETWORK)
                    fresh = FeedValidators.Saved(r.header("ETag"), r.header("Last-Modified"))
                    r.body.bytesCapped(MAX_FEED_BYTES)
                }
            } catch (e: FeedException) {
                throw e
            } catch (e: TooLargeException) {
                throw FeedException(FeedProblem.NOT_A_FEED, e)
            } catch (e: IOException) {
                throw FeedException(FeedProblem.NETWORK, e)
            }
            val feed = FeedParser.parse(bytes) ?: throw FeedException(FeedProblem.NOT_A_FEED)
            FeedPreview(url, feed, fresh)
        }

    /** Follows a feed (or returns the one already followed). Existing episodes don't count as new. */
    suspend fun follow(preview: FeedPreview, fallbackImage: String? = null): String {
        val id = PodcastIds.podcastId(preview.feedUrl)
        if (dao.get(id) != null) return id
        // Already followed under another id: at its old address before the feed moved, or as http vs https.
        val key = PodcastIds.feedKey(preview.feedUrl)
        dao.all().firstOrNull { PodcastIds.feedKey(it.feedUrl) == key }?.let { return it.id }
        val f = preview.feed
        dao.insert(
            Podcast(
                id = id,
                feedUrl = preview.feedUrl,
                title = f.title,
                author = f.author,
                description = f.description,
                imageUrl = f.imageUrl ?: fallbackImage,
                lastRefreshedAt = System.currentTimeMillis(),
                sortOrder = dao.nextSortOrder()
            )
        )
        dao.insertEpisodes(f.items.map { it.toEpisode(id, isNew = false) })
        // The feed was just fetched: its version is kept, so the first refresh can be a short "not changed".
        validators.put(id, preview.feedUrl, preview.validators)
        schedulePeriodicRefresh()
        return id
    }

    suspend fun followUrl(link: String, fallbackImage: String? = null): String =
        // A search hit brings its own catalogue artwork, which beats an episode's picture.
        follow(fetch(link, findCover = fallbackImage == null), fallbackImage)

    /** Brings a podcast's episode list up to date. New episodes are marked new. Fails quietly when offline. */
    suspend fun refresh(id: String): Boolean {
        val p = dao.get(id) ?: return false
        val saved = validators.get(id, p.feedUrl)
        val preview = runCatching { fetchFeed(p.feedUrl, saved) }.getOrElse {
            Log.i(TAG, "Refresh of ${p.feedUrl} failed: ${it.message}")
            return false
        }
        if (preview == null) {
            // Not changed since the last refresh: nothing to read, only the time of the check moves.
            dao.updateFromFeed(id, p.title, p.author, p.description, p.imageUrl, System.currentTimeMillis())
            restoreFromBackup(id)
            settleNew(id)
            autoDownload(id)
            return true
        }
        val f = preview.feed
        dao.updateFromFeed(
            id,
            f.title,
            f.author,
            f.description,
            f.imageUrl ?: p.imageUrl ?: FeedImages.newestEpisodeImage(f.items),
            System.currentTimeMillis()
        )
        // The publisher moved the feed: follow it there from now on. The podcast keeps its id and episodes.
        PodcastIds.movedFeed(p.feedUrl, f.newFeedUrl)?.let { dao.setFeedUrl(id, it) }
        val stored = dao.episodeAddresses(id)
        val matched = EpisodeMatch.match(id, f.items, stored.map { EpisodeMatch.Stored(it.id, it.audioUrl) })
        val old = f.items.zip(matched).mapNotNull { (item, storedId) ->
            storedId?.let { item.toEpisode(id, isNew = false).copy(id = it) }
        }
        val fresh = f.items.zip(matched).filter { it.second == null }.map { it.first }
        // Episodes that left the feed go, unless something depends on them (see untouchedEpisodeIds). A cut-off
        // or empty feed prunes nothing: its list may simply be incomplete.
        val inFeed = matched.filterNotNull().toSet()
        val gone = if (f.complete && f.items.isNotEmpty()) {
            dao.untouchedEpisodeIds(id).filter { it !in inFeed }
        } else {
            emptyList()
        }
        // A podcast followed with an empty feed should not light up its whole back catalogue later.
        // Unfollowed while the feed loaded: its episodes have nowhere to go, which is fine.
        if (dao.get(id) == null) return false
        runCatching {
            dao.applyFeedRefresh(
                old,
                fresh.map { it.toEpisode(id, isNew = stored.isNotEmpty()) },
                gone
            )
        }.onSuccess {
            // Kept only once the episodes are stored, so a "not changed" answer never hides episodes never saved.
            validators.put(id, p.feedUrl, preview.validators)
            restoreFromBackup(id)
            settleNew(id)
            // Only episodes that are really new: the first fill of a podcast followed with an empty feed is not news.
            // Old episodes that only now reached the list (a longer feed, changed ids) are not news.
            val recent = fresh.filter { it.publishedAt >= System.currentTimeMillis() - NEW_EPISODE_MAX_AGE_MS }
            if (p.notifyNew && stored.isNotEmpty() && recent.isNotEmpty()) {
                NewEpisodesNotification.show(context, p, recent.map { it.title })
            }
            autoDownload(id)
        }.onFailure { Log.i(TAG, "Episodes of an unfollowed podcast were dropped: ${it.message}") }
        return true
    }

    /** Refreshes every podcast, at most once per [minIntervalMs]. */
    suspend fun refreshAll(minIntervalMs: Long = 0) = refreshLock.withLock {
        if (System.currentTimeMillis() - lastRefreshAllAt < minIntervalMs) return@withLock
        // A few feeds at a time: a slow or dead host no longer holds up every podcast after it.
        val gate = Semaphore(PARALLEL_REFRESHES)
        val answered = coroutineScope {
            dao.all().map { p -> async { gate.withPermit { refresh(p.id) } } }.awaitAll()
        }
        // Counted from when it finished, so a refresh cut short never holds back the next one. One where no feed
        // answered (offline) doesn't count, so the next visit tries again.
        if (answered.any { it }) lastRefreshAllAt = System.currentTimeMillis()
    }

    /** "Mark all as seen": nothing in this podcast is new any more. */
    fun markSeen(id: String) {
        scope.launch { dao.clearNew(id) }
    }

    /** "Mark all as seen" across every podcast. */
    fun markAllSeen() {
        scope.launch { dao.clearAllNew() }
    }

    /** The listener looked at this one episode. */
    fun markEpisodeSeen(episodeId: String) {
        scope.launch { dao.clearNewEpisode(episodeId) }
    }

    /** An episode nobody touched stops being new after a month, so the count never grows without end. */
    private suspend fun settleNew(id: String) = dao.clearNewBefore(id, System.currentTimeMillis() - STAYS_NEW_MS)

    suspend fun setSkips(id: String, introSec: Int, outroSec: Int) = dao.setSkips(id, introSec, outroSec)

    suspend fun setOldestFirst(id: String, oldestFirst: Boolean) {
        dao.setOldestFirst(id, oldestFirst)
        autoDownload(id)
    }

    /** "Download new episodes": turned on, the next few unplayed episodes start downloading over Wi-Fi at once. */
    suspend fun setAutoDownload(id: String, on: Boolean) {
        dao.setAutoDownload(id, on)
        if (on) autoDownload(id)
    }

    suspend fun setNotifyNew(id: String, on: Boolean) = dao.setNotifyNew(id, on)

    /**
     * Keeps the next [AutoDownload.KEEP] unplayed episodes of a podcast downloaded, when it asks for that, and lets
     * go of the app's own earlier downloads outside those.
     */
    suspend fun autoDownload(id: String) {
        val p = dao.get(id) ?: return
        if (!p.autoDownload) return
        val queued = db.queue().ids().toSet()
        val loaded = withContext(Dispatchers.Main) { loadedItemId() }
        val candidates = dao.episodesOf(id).map {
            AutoDownload.Candidate(
                it.id,
                it.played,
                it.publishedAt,
                it.download,
                automatic = it.autoDownloaded,
                declined = it.downloadDeclined,
                wanted = it.positionMs > 0 || it.lastPlayedAt != null || it.isFavourite || it.id in queued ||
                    it.id == loaded
            )
        }
        val plan = AutoDownload.plan(candidates, p.oldestFirst)
        plan.remove.forEach { dropDownload(it) }
        plan.download.forEach { download(it, wifiOnly = true) }
    }

    suspend fun rename(id: String, title: String) {
        val p = dao.get(id) ?: return
        val t = title.trim()
        dao.setCustomTitle(id, t.takeIf { it.isNotEmpty() && it != p.title })
    }

    /** Keeps the listener's publisher name, or goes back to the feed's when it is cleared or the same. */
    suspend fun setAuthor(id: String, author: String) {
        val p = dao.get(id) ?: return
        val a = author.trim()
        dao.setCustomAuthor(id, a.takeIf { it.isNotEmpty() && it != p.author.trim() })
    }

    /** Copies a picked image into the app and uses it instead of the feed's. */
    suspend fun setImage(id: String, uri: Uri) = withContext(Dispatchers.IO) {
        val p = dao.get(id) ?: return@withContext
        val dir = podcastDir(context, id).apply { mkdirs() }
        val target = File(dir, "image-${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            ?: return@withContext
        ImageShrink.shrink(target)
        p.customImagePath?.let { File(it).delete() }
        dao.setCustomImage(id, target.absolutePath)
    }

    /** Goes back to the feed's own image. */
    suspend fun resetImage(id: String) = withContext(Dispatchers.IO) {
        val p = dao.get(id) ?: return@withContext
        p.customImagePath?.let { File(it).delete() }
        dao.setCustomImage(id, null)
        dao.setCustomImageDrive(id, null, null)
    }

    /** Marks an episode a favourite (newest first in Favourites), or takes it off. */
    suspend fun setFavourite(episodeId: String, on: Boolean) =
        dao.setFavourite(episodeId, if (on) System.currentTimeMillis() else null)

    /** Puts a favourite back exactly as it was (null: not one), for Undo. */
    suspend fun setFavouritedAt(episodeId: String, at: Long?) = dao.setFavourite(episodeId, at)

    /** The Podcasts tab in the listener's order, first to last. */
    suspend fun setOrder(ids: List<String>) = dao.setOrder(ids)

    /**
     * Marks the favourites, places, played episodes and bookmarks a restore brought back, now that the feed's
     * episodes are stored. Runs once.
     */
    private suspend fun restoreFromBackup(id: String) {
        val favourites = pendingFavourites.get(id)
        val listened = pendingListening.get(id)
        if (favourites.isEmpty() && listened.isEmpty()) return
        val stored = dao.episodeAddresses(id).map { EpisodeMatch.Stored(it.id, it.audioUrl) }
        // A feed that answered without episodes says nothing about them: wait for one that has some.
        if (stored.isEmpty()) return
        FavouriteRestore.match(id, favourites, stored).forEach { (episodeId, at) -> dao.setFavourite(episodeId, at) }
        ListeningRestore.apply(db, id, listened, stored)
        pendingFavourites.clear(id)
        pendingListening.clear(id)
    }

    /** Marking as unplayed on purpose starts the episode over; see [restorePlace] for Undo. */
    suspend fun setPlayed(episodeId: String, played: Boolean) {
        dao.setPlayed(episodeId, played)
        if (!played) dao.setPosition(episodeId, 0)
    }

    /** Puts [before] back as it was before it was marked played or unplayed: its mark, its place and its dot. */
    suspend fun restorePlace(before: Episode) =
        dao.restorePlace(before.id, before.played, before.positionMs, before.isNew)

    /** Stops following and deletes downloaded episodes from the phone. Call [beforeDelete] to unload the player. */
    suspend fun unsubscribe(id: String, beforeDelete: suspend () -> Unit) = withContext(Dispatchers.IO) {
        // Queued and running downloads too, not just finished ones, or they keep spending data.
        val work = WorkManager.getInstance(context)
        dao.episodeIds(id).forEach { work.cancelUniqueWork(downloadName(it)) }
        beforeDelete()
        // Remembered in library.json, so another phone's backup never follows it again.
        val feed = dao.get(id)?.feedUrl.orEmpty()
        Removals.of(context.filesDir).add(
            SnapshotRemoval(SnapshotRemoval.PODCAST, id, feed, System.currentTimeMillis())
        )
        dao.delete(id)
        podcastDir(context, id).deleteRecursively()
        // Nothing of it is left behind: the feed's "changed since" notes and the car's copy of its image.
        validators.put(id, feed, null)
        CoverProvider.forgetArt(context.filesDir, id)
    }

    /** Downloads an episode. [wifiOnly] (automatic downloads) waits for an unmetered network. */
    fun download(episodeId: String, wifiOnly: Boolean = false) {
        scope.launch {
            dao.queueDownload(episodeId, automatic = wifiOnly)
            val request = OneTimeWorkRequestBuilder<EpisodeDownloadWorker>()
                .setInputData(workDataOf(KEY_EPISODE_ID to episodeId))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .setRequiresStorageNotLow(true)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(DOWNLOAD_TAG)
                .build()
            // A tap on Download replaces an automatic download still waiting for Wi-Fi; automatic ones never
            // replace anything.
            val policy = if (wifiOnly) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE
            WorkManager.getInstance(context).enqueueUniqueWork(downloadName(episodeId), policy, request)
        }
    }

    /** True while an episode download is running, so an app update can wait for it. */
    suspend fun downloadRunning(): Boolean =
        WorkManager.getInstance(context).getWorkInfosByTagFlow(DOWNLOAD_TAG).first()
            .any { it.state == WorkInfo.State.RUNNING }

    /**
     * The listener cancels a download or removes a downloaded episode (it streams again). "Download new episodes"
     * doesn't fetch it again.
     */
    suspend fun removeDownload(episodeId: String) {
        dropDownload(episodeId)
        dao.declineDownload(episodeId)
    }

    /** Takes a download off the phone, or out of the queue, without the listener having asked. */
    suspend fun dropDownload(episodeId: String) = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork(downloadName(episodeId))
        val e = dao.episode(episodeId) ?: return@withContext
        // The finished file and any partial one are both named after the episode.
        podcastDir(context, e.podcastId).listFiles()?.filter { it.name.startsWith(e.id + ".") }?.forEach { it.delete() }
        dao.setDownload(episodeId, DownloadState.NONE, null)
    }

    /** Download progress 0..1 while running, else null. */
    fun downloadProgress(episodeId: String): Flow<Float?> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(downloadName(episodeId)).map { infos ->
            infos.firstOrNull { it.state == WorkInfo.State.RUNNING }?.progress?.getFloat(KEY_PROGRESS, 0f)
        }

    /**
     * Downloads that were interrupted (for example by a crash) and lost their work are queued again. Runs once per
     * process; a download that still has work queued or running is left alone, so it is never restarted from zero.
     */
    suspend fun requeueDownloads() = withContext(Dispatchers.IO) {
        val work = WorkManager.getInstance(context)
        dao.pendingDownloads().forEach { e ->
            val alive = runCatching { work.getWorkInfosForUniqueWork(downloadName(e.id)).get() }
                .getOrDefault(emptyList())
                .any { !it.state.isFinished }
            if (!alive) download(e.id, wifiOnly = e.autoDownloaded)
        }
    }

    /** Keeps the 6-hourly refresh scheduled whenever any podcast is followed, also after a restore from Drive. */
    suspend fun ensurePeriodicRefresh() {
        if (dao.all().isNotEmpty()) schedulePeriodicRefresh()
    }

    fun schedulePeriodicRefresh() = schedulePeriodicRefresh(context)

    private fun FeedItem.toEpisode(podcastId: String, isNew: Boolean) = Episode(
        id = PodcastIds.episodeId(podcastId, guid),
        podcastId = podcastId,
        guid = guid,
        title = title,
        publishedAt = publishedAt,
        audioUrl = audioUrl,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        imageUrl = imageUrl,
        isNew = isNew,
        chaptersUrl = chaptersUrl,
        transcriptUrl = transcriptUrl,
        transcriptType = transcriptType,
        description = description
    )

    companion object {
        private const val TAG = "Podcasts"
        private const val DOWNLOAD_TAG = "episode-download"
        const val USER_AGENT = "Audiobook/1.0 (Android; podcast player)"
        const val KEY_EPISODE_ID = "episodeId"
        const val KEY_PROGRESS = "progress"
        private const val REFRESH_WORK = "podcast-refresh"

        /** Only episodes published this recently are announced as new. */
        private const val NEW_EPISODE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

        /** How long an untouched episode counts as new. */
        private const val STAYS_NEW_MS = 30L * 24 * 60 * 60 * 1000

        /** Feeds fetched at the same time when refreshing them all. */
        private const val PARALLEL_REFRESHES = 4

        /** The longest one feed may take, from connecting to the last byte. */
        private const val FEED_CALL_TIMEOUT_SEC = 45L

        /** Refreshes every followed podcast about every 6 hours in the background. */
        fun schedulePeriodicRefresh(context: Context) {
            val request = PeriodicWorkRequestBuilder<FeedRefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(REFRESH_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun downloadName(episodeId: String) = "episode-$episodeId"

        fun podcastDir(context: Context, podcastId: String) = File(File(context.filesDir, "podcasts"), podcastId)
    }
}
