package no.highres.audiobook.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.future
import no.highres.audiobook.AppContainer
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.MainActivity
import no.highres.audiobook.auto.BrowseIds
import no.highres.audiobook.auto.CarLibrary

/**
 * Puts the engine's player on the lock screen, in the notification, on Bluetooth buttons and in Android Auto.
 * Android Auto browses the library through [CarLibrary]; a picked row plays through the same engine as the phone.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as AudiobookApp).container
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val library = CarLibrary(this, container.db, container.upNext)
        session = MediaLibrarySession.Builder(this, container.engine.sessionPlayer, Callback(container, library))
            .setSessionActivity(open)
            .build()
    }

    @OptIn(UnstableApi::class)
    private class Callback(private val container: AppContainer, private val library: CarLibrary) :
        MediaLibrarySession.Callback {
        private val engine get() = container.engine

        // A headset or car pressed play while nothing was loaded: continue the last book.
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = container.appScope.future {
            engine.prepareForResumption() ?: throw UnsupportedOperationException("Nothing to resume")
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(library.root(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = container.appScope.future {
            val all = library.children(parentId)
            LibraryResult.ofItemList(all.page(page, pageSize), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = container.appScope.future {
            library.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError<MediaItem>(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = container.appScope.future {
            session.notifySearchResultChanged(browser, query, library.search(query).size, params)
            LibraryResult.ofVoid(params)
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = container.appScope.future {
            LibraryResult.ofItemList(library.search(query).page(page, pageSize), params)
        }

        /**
         * The car picked a row, or voice search asked for something: load it through the engine (saved place,
         * speed, skips, smart rewind), then tell the session what plays now.
         */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val picked = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
            // Items that already carry their audio come from the app itself: keep Media3's own handling.
            if (picked == null || picked.localConfiguration != null) {
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            return container.appScope.future {
                val query = picked.requestMetadata.searchQuery
                val itemId = BrowseIds.itemIdOf(picked.mediaId)
                    ?: query?.let { library.bestMatch(it) }
                    // "Play Audiobook" with no title: continue what was playing.
                    ?: engine.loadedId()
                    ?: container.listening.lastPlayedId()
                    ?: throw UnsupportedOperationException("Nothing to play")
                if (!engine.load(itemId, play = true)) throw UnsupportedOperationException("Not on the phone")
                if (BrowseIds.isQueued(picked.mediaId)) container.upNext.remove(itemId)
                engine.sessionItemsNow() ?: throw UnsupportedOperationException("Nothing loaded")
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        // The player belongs to the engine and lives as long as the process.
        session?.release()
        session = null
        super.onDestroy()
    }
}

/** One page of a browse list, as the car asks for it. */
private fun List<MediaItem>.page(page: Int, pageSize: Int): List<MediaItem> {
    if (pageSize <= 0) return this
    val from = page.toLong() * pageSize
    if (from >= size) return emptyList()
    return subList(from.toInt(), minOf(size, (from + pageSize).toInt()))
}
