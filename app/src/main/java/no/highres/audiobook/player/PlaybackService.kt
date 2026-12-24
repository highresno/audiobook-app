package no.highres.audiobook.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import no.highres.audiobook.AppContainer
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.MainActivity
import no.highres.audiobook.R
import no.highres.audiobook.auto.BrowseIds
import no.highres.audiobook.auto.CarLibrary
import no.highres.audiobook.auto.CarRefresh
import no.highres.audiobook.auto.TrustedCallers

/**
 * Puts the engine's player on the lock screen, in the notification, on Bluetooth buttons and in Android Auto.
 * Android Auto browses the library through [CarLibrary]; a picked row plays through the same engine as the phone.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private var buttonsJob: Job? = null
    private var carRefreshJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as AudiobookApp).container
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_PLAYER),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val library = CarLibrary(this, container.db, container.upNext)
        session = MediaLibrarySession.Builder(this, container.engine.sessionPlayer, Callback(container, library))
            .setSessionActivity(open)
            .setMediaButtonPreferences(skipButtons(container.engine.settings))
            .build()
        // The notification, lock screen and car show the listener's own skip lengths, not "previous/next track".
        buttonsJob = container.appScope.launch {
            container.settings.playback.collect { prefs ->
                session?.setMediaButtonPreferences(skipButtons(PlaybackSettings.from(prefs)))
            }
        }
        carRefreshJob = container.appScope.launch { refreshCarLists(container, library) }
    }

    /**
     * Media3 doesn't tell a connected car that a list changed: a new book, a finished one, a downloaded episode or
     * an Up next change only showed after reconnecting. Each change is sent once things settle for a moment.
     */
    @kotlin.OptIn(FlowPreview::class)
    private suspend fun refreshCarLists(container: AppContainer, library: CarLibrary) = coroutineScope {
        fun notify(vararg parents: String) {
            val s = session ?: return
            launch {
                for (parent in parents) s.notifyChildrenChanged(parent, library.children(parent).size, null)
            }
        }
        launch {
            container.db.books().observeAll().map { CarRefresh.bookRows(it) }.distinctUntilChanged()
                .drop(1).debounce(CAR_REFRESH_DEBOUNCE_MS)
                .collect { notify(BrowseIds.CONTINUE, BrowseIds.BOOKS, BrowseIds.UP_NEXT) }
        }
        launch {
            container.db.podcasts().observeAll().distinctUntilChanged()
                .drop(1).debounce(CAR_REFRESH_DEBOUNCE_MS)
                .collect { notify(BrowseIds.PODCASTS, BrowseIds.CONTINUE) }
        }
        launch {
            container.upNext.ids.distinctUntilChanged()
                .drop(1).debounce(CAR_REFRESH_DEBOUNCE_MS)
                .collect { notify(BrowseIds.UP_NEXT) }
        }
    }

    private fun skipButtons(s: PlaybackSettings): List<CommandButton> {
        val backSec = s.skipBackMs / 1000
        val forwardSec = s.skipForwardMs / 1000
        val back = CommandButton.Builder(iconFor(SkipIcons.back(backSec)))
            .setPlayerCommand(Player.COMMAND_SEEK_BACK)
            .setDisplayName(resources.getQuantityString(R.plurals.skip_back, backSec.toInt(), backSec.toInt()))
            .setSlots(CommandButton.SLOT_BACK)
            .build()
        val forward = CommandButton.Builder(iconFor(SkipIcons.forward(forwardSec)))
            .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
            .setDisplayName(resources.getQuantityString(R.plurals.skip_forward, forwardSec.toInt(), forwardSec.toInt()))
            .setSlots(CommandButton.SLOT_FORWARD)
            .build()
        return listOf(back, forward)
    }

    private fun iconFor(icon: SkipIcon): Int = when (icon) {
        SkipIcon.BACK_5 -> CommandButton.ICON_SKIP_BACK_5
        SkipIcon.BACK_10 -> CommandButton.ICON_SKIP_BACK_10
        SkipIcon.BACK_15 -> CommandButton.ICON_SKIP_BACK_15
        SkipIcon.BACK_30 -> CommandButton.ICON_SKIP_BACK_30
        SkipIcon.BACK -> CommandButton.ICON_SKIP_BACK
        SkipIcon.FORWARD_5 -> CommandButton.ICON_SKIP_FORWARD_5
        SkipIcon.FORWARD_10 -> CommandButton.ICON_SKIP_FORWARD_10
        SkipIcon.FORWARD_15 -> CommandButton.ICON_SKIP_FORWARD_15
        SkipIcon.FORWARD_30 -> CommandButton.ICON_SKIP_FORWARD_30
        SkipIcon.FORWARD -> CommandButton.ICON_SKIP_FORWARD
    }

    @OptIn(UnstableApi::class)
    private class Callback(private val container: AppContainer, private val library: CarLibrary) :
        MediaLibrarySession.Callback {
        private val engine get() = container.engine
        private val cars = mutableSetOf<MediaSession.ControllerInfo>()

        // The updater must not restart the app while a car is connected, so connected car controllers are tracked.
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            if (controller.packageName in TrustedCallers.CAR) {
                cars += controller
                engine.carConnected = true
            }
            val accepted = super.onConnect(session, controller)
            if (mayChangeItems(controller)) return accepted
            // Any other app may play, pause, seek and skip, but not choose what plays (or hand the player its own
            // audio address).
            val transport = accepted.availablePlayerCommands.buildUpon()
                .remove(Player.COMMAND_SET_MEDIA_ITEM)
                .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(transport)
                .setAvailableSessionCommands(accepted.availableSessionCommands)
                .build()
        }

        private fun mayChangeItems(controller: MediaSession.ControllerInfo): Boolean = TrustedCallers.mayChangeItems(
            controller.packageName,
            container.context.packageName,
            trusted = controller.isTrusted,
            uid = controller.uid,
            legacyPackage = MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME
        )

        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (cars.remove(controller)) engine.carConnected = cars.isNotEmpty()
        }

        // A headset or car pressed play while nothing was loaded: continue the last book.
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = container.appScope.future {
            engine.prepareForResumption() ?: throw UnsupportedOperationException("Nothing to resume")
        }

        /** Browsing the library is for Android Auto, the system and this app; any other app is refused. */
        private fun mayBrowse(browser: MediaSession.ControllerInfo): Boolean = TrustedCallers.allowed(
            browser.packageName,
            container.context.packageName,
            trusted = browser.isTrusted,
            uid = browser.uid
        )

        private fun <T : Any> denied(): LibraryResult<T> =
            LibraryResult.ofError<T>(SessionError.ERROR_PERMISSION_DENIED)

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            when {
                !mayBrowse(browser) -> denied<MediaItem>()

                // Android 10-12 build their "resume" card from this root's first child: the last item.
                params?.isRecent == true ->
                    LibraryResult.ofItem(library.recentRoot(), LibraryParams.Builder().setRecent(true).build())

                else -> LibraryResult.ofItem(library.root(), params)
            }
        )

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = container.appScope.future {
            if (!mayBrowse(browser)) return@future denied<ImmutableList<MediaItem>>()
            val all = if (parentId == BrowseIds.RECENT) {
                library.recent(engine.loadedId() ?: container.listening.lastPlayableId())
            } else {
                library.children(parentId)
            }
            LibraryResult.ofItemList(all.page(page, pageSize), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = container.appScope.future {
            if (!mayBrowse(browser)) return@future denied<MediaItem>()
            library.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError<MediaItem>(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = container.appScope.future {
            if (!mayBrowse(browser)) return@future denied<Void>()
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
            if (!mayBrowse(browser)) return@future denied<ImmutableList<MediaItem>>()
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
            // Belt and braces: a controller without the command never gets here, but never trust that alone.
            if (!mayChangeItems(controller)) {
                return Futures.immediateFailedFuture(UnsupportedOperationException("Not allowed"))
            }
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
                    ?: container.listening.lastPlayableId()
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

    private companion object {
        const val CAR_REFRESH_DEBOUNCE_MS = 1_500L
    }

    override fun onDestroy() {
        buttonsJob?.cancel()
        buttonsJob = null
        carRefreshJob?.cancel()
        carRefreshJob = null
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
