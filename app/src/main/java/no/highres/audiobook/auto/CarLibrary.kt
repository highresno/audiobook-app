package no.highres.audiobook.auto

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import kotlinx.coroutines.flow.first
import no.highres.audiobook.R
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.player.UpNext

/**
 * The car's browse tree as Media3 [MediaItem]s, read from the database each time the car asks, so it always
 * matches the phone. What goes into each tab is decided by [BrowseTree].
 */
@OptIn(UnstableApi::class)
class CarLibrary(private val context: Context, private val db: AppDatabase, private val upNext: UpNext) {
    fun root(): MediaItem = folder(BrowseIds.ROOT, context.getString(R.string.app_name))

    /** The root for Android 10-12's resumption card: its only child is the last item, [lastItemId]. */
    fun recentRoot(): MediaItem = folder(BrowseIds.RECENT, context.getString(R.string.app_name))

    suspend fun recent(lastItemId: String?): List<MediaItem> =
        listOfNotNull(lastItemId?.let { item(BrowseIds.item(it)) })

    suspend fun children(parentId: String): List<MediaItem> {
        BrowseIds.podcastIdOf(parentId)?.let { return episodesOf(it) }
        return when (parentId) {
            BrowseIds.ROOT -> BrowseIds.TABS.map { folder(it, context.getString(tabTitle(it)), style = tabStyle(it)) }

            BrowseIds.CONTINUE -> {
                val (entries, items) = everything(recentEpisodesOnly = true)
                BrowseTree.continueListening(entries).mapNotNull { items[it.id] }
            }

            BrowseIds.UP_NEXT -> upNextItems()

            BrowseIds.BOOKS -> {
                val books = db.books().all()
                val byId = books.associateBy { it.id }
                BrowseTree.books(books.map(::bookEntry)).mapNotNull { e -> byId[e.id]?.let { bookItem(it) } }
            }

            BrowseIds.PODCASTS -> db.podcasts().all().map { p ->
                folder(BrowseIds.podcast(p.id), p.shownTitle, artwork = podcastArtwork(p), podcast = true)
            }

            else -> emptyList()
        }
    }

    /** One row, for the car asking about an id it was given before. */
    suspend fun item(mediaId: String): MediaItem? {
        if (mediaId == BrowseIds.ROOT) return root()
        if (mediaId in BrowseIds.TABS) return folder(mediaId, context.getString(tabTitle(mediaId)))
        BrowseIds.podcastIdOf(mediaId)?.let { id ->
            val p = db.podcasts().get(id) ?: return null
            return folder(mediaId, p.shownTitle, artwork = podcastArtwork(p), podcast = true)
        }
        val itemId = BrowseIds.itemIdOf(mediaId) ?: return null
        db.books().get(itemId)?.let { return bookItem(it, mediaId) }
        val e = db.podcasts().episode(itemId) ?: return null
        val p = db.podcasts().get(e.podcastId) ?: return null
        return episodeItem(e, p, mediaId)
    }

    /** Voice search ("play Dune on Audiobook"): books and listened episodes whose title or author matches. */
    suspend fun search(query: String): List<MediaItem> {
        val (entries, items) = everything(recentEpisodesOnly = false)
        return BrowseTree.search(query, entries).mapNotNull { items[it.id] }
    }

    /** The id voice search should play: the best match, or null. */
    suspend fun bestMatch(query: String): String? {
        val (entries, _) = everything(recentEpisodesOnly = false)
        return BrowseTree.search(query, entries, limit = 1).firstOrNull()?.id
    }

    private suspend fun upNextItems(): List<MediaItem> {
        val podcasts = db.podcasts().all().associateBy { it.id }
        return upNext.entries.first().mapNotNull { q ->
            val id = BrowseIds.queued(q.itemId)
            if (q.isEpisode) {
                val e = db.podcasts().episode(q.itemId) ?: return@mapNotNull null
                podcasts[e.podcastId]?.let { episodeItem(e, it, id) }
            } else {
                db.books().get(q.itemId)?.takeIf { it.storage.hasAudio }?.let { bookItem(it, id) }
            }
        }
    }

    private suspend fun episodesOf(podcastId: String): List<MediaItem> {
        val p = db.podcasts().get(podcastId) ?: return emptyList()
        return episodesFor(p).map { episodeItem(it, p) }
    }

    /** In the podcast's own order: the newest, or for a series heard oldest first, the next ones not played. */
    private suspend fun episodesFor(p: Podcast): List<Episode> = if (p.oldestFirst) {
        db.podcasts().nextEpisodes(p.id, BrowseTree.EPISODES_PER_PODCAST)
    } else {
        db.podcasts().newestEpisodes(p.id, BrowseTree.EPISODES_PER_PODCAST)
    }

    /** Books and episodes as entries for [BrowseTree], with the row each would show. */
    private suspend fun everything(recentEpisodesOnly: Boolean): Pair<List<CarEntry>, Map<String, MediaItem>> {
        val books = db.books().all()
        val podcasts = db.podcasts().all().associateBy { it.id }
        val episodes = if (recentEpisodesOnly) {
            db.podcasts().recentlyPlayed(BrowseTree.CONTINUE_LIMIT)
        } else {
            podcasts.values.flatMap { episodesFor(it) }
        }
        val entries = books.map(::bookEntry) +
            episodes.mapNotNull { e -> podcasts[e.podcastId]?.let { episodeEntry(e, it) } }
        val items = books.associate { it.id to bookItem(it) } +
            episodes.mapNotNull { e -> podcasts[e.podcastId]?.let { e.id to episodeItem(e, it) } }
        return entries to items
    }

    private fun bookEntry(b: Book) = CarEntry(
        id = b.id,
        title = b.title,
        subtitle = b.author,
        lastPlayedAt = b.lastPlayedAt,
        started = b.status == BookStatus.IN_PROGRESS,
        finished = b.status == BookStatus.FINISHED,
        playable = b.storage.hasAudio,
        progress = b.progress
    )

    private fun episodeEntry(e: Episode, p: Podcast) = CarEntry(
        id = e.id,
        title = e.title,
        subtitle = p.shownTitle,
        lastPlayedAt = e.lastPlayedAt,
        started = e.positionMs > 0,
        finished = e.played,
        playable = true,
        progress = if (e.durationMs > 0) (e.positionMs.toFloat() / e.durationMs).coerceIn(0f, 1f) else 0f
    )

    private fun bookItem(b: Book, mediaId: String = BrowseIds.item(b.id)): MediaItem = playable(
        mediaId,
        title = b.title,
        subtitle = b.author,
        artwork = b.coverPath?.let { CoverProvider.bookUri(b.id, it) },
        entry = bookEntry(b),
        episode = false
    )

    private fun episodeItem(e: Episode, p: Podcast, mediaId: String = BrowseIds.item(e.id)): MediaItem = playable(
        mediaId,
        title = e.title,
        subtitle = p.shownTitle,
        artwork = podcastArtwork(p),
        entry = episodeEntry(e, p),
        episode = true
    )

    private fun playable(
        mediaId: String,
        title: String,
        subtitle: String,
        artwork: Uri?,
        entry: CarEntry,
        episode: Boolean
    ): MediaItem {
        val extras = Bundle().apply {
            val status = when {
                entry.finished -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED
                entry.started -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED
                else -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED
            }
            putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, status)
            if (status == MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED) {
                putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE, entry.progress.toDouble())
            }
        }
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(subtitle)
                    .setArtworkUri(artwork)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(
                        if (episode) MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE else MediaMetadata.MEDIA_TYPE_AUDIO_BOOK
                    )
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private fun folder(
        id: String,
        title: String,
        artwork: Uri? = null,
        podcast: Boolean = false,
        style: Bundle? = null
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtworkUri(artwork)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(
                    if (podcast) MediaMetadata.MEDIA_TYPE_PODCAST else MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                )
                .setExtras(style)
                .build()
        )
        .build()

    /** Tells the car to show a tab's covers in a grid or its items as rows ([BrowseTree.layoutOf]). */
    private fun tabStyle(tabId: String): Bundle {
        val value = when (BrowseTree.layoutOf(tabId)) {
            BrowseTree.Layout.GRID -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
            BrowseTree.Layout.LIST -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        }
        return Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, value)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, value)
        }
    }

    /**
     * Always a [CoverProvider] link: the car ignores web addresses. A custom image chosen on the phone is a file;
     * the feed's image is fetched and kept the first time the car asks. Episodes show their podcast's image.
     */
    private fun podcastArtwork(p: Podcast): Uri? = when {
        p.customImagePath != null -> CoverProvider.podcastUri(p.id, p.customImagePath)
        else -> p.imageUrl?.let { CoverProvider.podcastArtUri(p.id, it) }
    }

    private fun tabTitle(id: String): Int = when (id) {
        BrowseIds.CONTINUE -> R.string.car_continue
        BrowseIds.UP_NEXT -> R.string.up_next
        BrowseIds.BOOKS -> R.string.car_books
        else -> R.string.tab_podcasts
    }
}
