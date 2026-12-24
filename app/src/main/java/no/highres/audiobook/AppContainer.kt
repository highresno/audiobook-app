package no.highres.audiobook

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.BookEditor
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.Bookmarks
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.FreeableBook
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.drive.DriveAuth
import no.highres.audiobook.drive.DriveSync
import no.highres.audiobook.drive.FreeUpResult
import no.highres.audiobook.drive.backupFingerprint
import no.highres.audiobook.drive.backupTriggers
import no.highres.audiobook.importer.BookImporter
import no.highres.audiobook.importer.ImportController
import no.highres.audiobook.importer.ImportService
import no.highres.audiobook.metadata.GenreFill
import no.highres.audiobook.metadata.MetadataSearch
import no.highres.audiobook.player.AmbienceLibrary
import no.highres.audiobook.player.AmbiencePlayer
import no.highres.audiobook.player.ListeningStore
import no.highres.audiobook.player.Loudness
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.player.PlaybackEngine
import no.highres.audiobook.player.PlaybackSettings
import no.highres.audiobook.player.SessionRecorder
import no.highres.audiobook.player.SleepTimerMode
import no.highres.audiobook.player.UpNext
import no.highres.audiobook.podcast.Podcasts
import no.highres.audiobook.resume.AutoResume
import no.highres.audiobook.settings.AppSettings
import no.highres.audiobook.settings.PlaybackPrefs
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.Toaster
import no.highres.audiobook.ui.format.fileSize
import no.highres.audiobook.ui.player.NewBookmark
import no.highres.audiobook.update.UpdateTiming
import no.highres.audiobook.update.Updater
import no.highres.audiobook.widget.WidgetInfo
import no.highres.audiobook.widget.WidgetRenderer

/** Manual dependency container. One instance per process, created in [AudiobookApp]. */
class AppContainer(val context: Context) {
    /**
     * Main-thread scope for app-lifetime work. Room switches to its own threads. A failure in one task is logged
     * and never takes the app (and playback) down with it.
     */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main +
            CoroutineExceptionHandler { _, e -> Log.e(TAG, "Background task failed", e) }
    )
    val db: AppDatabase by lazy { AppDatabase.create(context) }

    /** The short notes with Undo at the bottom of the screen. */
    val toasts = Toaster(appScope)
    val settings: AppSettings by lazy { AppSettings(context) }

    /**
     * The Playback and Appearance choices, read once and then kept up to date. Screens start from the saved values,
     * so a changed skip length never shows the default for a frame first.
     */
    val playbackPrefs: StateFlow<PlaybackPrefs> by lazy {
        settings.playback.stateIn(appScope, SharingStarted.Eagerly, PlaybackPrefs())
    }
    val drive: DriveSync by lazy { DriveSync(context, db, settings, DriveAuth(context), appScope) }
    val importer: BookImporter by lazy { BookImporter(context, db.books()) }
    val editor: BookEditor by lazy { BookEditor(context, db.books()) }
    val metadata: MetadataSearch by lazy { MetadataSearch() }
    val imports: ImportController by lazy {
        ImportController(importer, appScope, keepAlive = {
            ImportService.start(context)
        }) { bookId ->
            appScope.launch { drive.enqueueUpload(bookId) }
            appScope.launch { genreFill.fillOne(bookId) }
        }
    }
    val listening: ListeningStore by lazy { ListeningStore(db.books(), db.podcasts()) }
    val podcasts: Podcasts by lazy { Podcasts(context, db, appScope, ::loadedItemId) }
    val upNext: UpNext by lazy { UpNext(db.queue()) }
    val bookmarks: Bookmarks by lazy { Bookmarks(db) }

    /** Resume when connected. Null before Android 13, which the You tab then leaves out. */
    val autoResume: AutoResume? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) AutoResume(context, settings) else null
    }

    /** Finds genres for Automatic ambience: after each import, and for older books once the app has started. */
    val genreFill: GenreFill by lazy { GenreFill(db.books(), metadata) }

    /** Downloaded ambience music (ADR 0008). */
    val ambienceLibrary: AmbienceLibrary by lazy { AmbienceLibrary(context) }

    private val engineLazy = lazy {
        PlaybackEngine(
            context,
            listening,
            appScope,
            initialPlaybackSettings(),
            upNext,
            SessionRecorder(db.sessions(), appScope),
            // A pause sends the place you stopped to the Drive backup a few minutes later.
            onPaused = { appScope.launch { if (settings.driveNow().connected) drive.scheduleBackup() } },
            feedChapters = { item ->
                val url = item.chaptersUrl
                val podcastId = item.podcastId
                if (url == null || podcastId == null) emptyList() else podcasts.extras.chapters(podcastId, item.id, url)
            },
            ambienceOut = AmbiencePlayer(context, ambienceLibrary, appScope),
            measureLoudness = { bookId ->
                Loudness.measure(db.books().files(bookId).map { File(it.localPath) to it.durationMs })
            }
        ).also { engine ->
            // Skip intervals and smart rewind follow the You tab at once.
            appScope.launch { settings.playback.collect { engine.settings = PlaybackSettings.from(it) } }
        }
    }
    val engine: PlaybackEngine by engineLazy

    /**
     * The listener's skip lengths and smart rewind, read off the main thread as the app starts (see
     * [preloadPlaybackSettings]), so a headset, widget or car that starts the app and skips at once uses them.
     * If the engine is made before they arrive, it starts with defaults and the settings collector corrects it
     * a moment later; the main thread never waits for the settings file.
     */
    @Volatile
    private var preloadedPlayback: PlaybackSettings? = null

    fun preloadPlaybackSettings() {
        appScope.launch(Dispatchers.IO) {
            val prefs = withTimeoutOrNull(INITIAL_SETTINGS_WAIT_MS) { settings.playback.first() }
            if (prefs != null) preloadedPlayback = PlaybackSettings.from(prefs)
        }
    }

    private fun initialPlaybackSettings(): PlaybackSettings = preloadedPlayback ?: PlaybackSettings()

    val updater: Updater by lazy {
        // Never restart the app for an update while listening or just paused, in the car, or during an import,
        // a Drive connect, a book transfer, a library backup or an episode download.
        Updater(context, settings, appScope) {
            val e = if (engineLazy.isInitialized()) engine else null
            val idle = UpdateTiming.mayRestart(
                wantsToPlay = e?.wantsToPlay == true || e?.state?.value?.isPlaying == true,
                lastActiveWallMs = e?.lastActiveWallMs ?: 0L,
                nowWallMs = System.currentTimeMillis(),
                carConnected = e?.carConnected == true,
                workRunning = imports.isRunning() ||
                    drive.connectState.value is ConnectState.Working ||
                    drive.transferRunning() ||
                    drive.backupRunning().first() ||
                    podcasts.downloadRunning()
            )
            !idle
        }
    }

    /**
     * Backs up library.json a few minutes after books, chapters, bookmarks, followed podcasts (and their order) or
     * favourite episodes change.
     */
    fun startLibraryBackupWatcher() {
        appScope.launch {
            combine(
                db.books().observeBackupKey(),
                db.books().observeChapterKey(),
                db.bookmarks().observeChangeKey(),
                db.podcasts().observeBackupKey(),
                db.podcasts().observeFavouriteKey()
            ) { b, ch, m, p, fav -> listOf(b, ch, m, p, fav) }
                // What was started, played or bookmarked in podcasts (ADR 0005).
                .combine(
                    combine(db.podcasts().observeListenedKey(), db.episodeBookmarks().observeAll()) { l, m -> l to m }
                ) { library, episodes -> library to episodes }
                // The You tab's choices go into library.json too.
                .combine(settings.playback) { library, prefs -> library to prefs }
                .combine(settings.drive.map { it.wifiOnly }.distinctUntilChanged()) { a, wifi -> a to wifi }
                .combine(settings.removePlayedAfterDays) { a, days -> a to days }
                .backupTriggers(BACKUP_DEBOUNCE_MS) { backupFingerprint(it) == lastBackupFingerprint() }
                .collect {
                    if (settings.driveNow().connected) drive.scheduleBackup()
                    rememberBackupFingerprint(backupFingerprint(it))
                }
        }
    }

    /**
     * The library as it was when a backup was last scheduled, kept across app runs: a change made seconds before
     * the app was closed is noticed at the next start instead of waiting for another change.
     */
    private val backupState by lazy { context.getSharedPreferences("backup_state", Context.MODE_PRIVATE) }

    private fun lastBackupFingerprint(): String? = backupState.getString(KEY_BACKUP_FINGERPRINT, null)

    private fun rememberBackupFingerprint(value: String) {
        backupState.edit { putString(KEY_BACKUP_FINGERPRINT, value) }
    }

    /** Set by the widget's taps (open the player, or its sleep timer); the app shell acts on it and clears it. */
    val playerRequest = MutableStateFlow<PlayerRequest?>(null)

    /** The bookmark whose "Add note" was tapped; the app shell shows its sheet, over the player or not. */
    val bookmarkNote = MutableStateFlow<NewBookmark?>(null)

    /** A podcast to show, from the "new episodes" notification; the app shell acts on it and clears it. */
    val podcastRequest = MutableStateFlow<String?>(null)

    private var widgetWatcherStarted = false

    /** The item loaded in the player, without creating the player when nothing ever played in this process. */
    fun loadedItemId(): String? = if (engineLazy.isInitialized()) engine.loadedId() else null

    /**
     * Removes an episode's download. When that episode is the one in the player (paused), it is loaded again as
     * a stream at the same place, so the mini player stays and nothing is lost. Call from the main thread.
     * [byListener]: they asked for it, so "Download new episodes" won't fetch it again.
     */
    suspend fun removeEpisodeDownload(episodeId: String, byListener: Boolean = true) {
        val wasLoaded = engineLazy.isInitialized() && engine.loadedId() == episodeId
        if (wasLoaded) engine.unloadIf { it.id == episodeId }
        if (byListener) podcasts.removeDownload(episodeId) else podcasts.dropDownload(episodeId)
        if (wasLoaded) engine.load(episodeId, play = false)
    }

    /** True while [freeUpFinished] checks Drive and removes books. */
    val freeingUp = MutableStateFlow(false)

    /** Takes these books' audio off the phone, one at a time, each only once Drive's copy is checked. */
    suspend fun freeUpFinished(books: List<FreeableBook>) {
        if (!freeingUp.compareAndSet(expect = false, update = true)) return
        try {
            val freed = books.filter { book ->
                val result = drive.freeUp(
                    book.id,
                    // Loaded, or marked not finished, meanwhile: the listener is in it again.
                    stillWanted = {
                        withContext(Dispatchers.Main) { engine.loadedId() != book.id } &&
                            db.books().get(book.id)?.status == BookStatus.FINISHED
                    }
                ) { engine.unloadIf { it.id == book.id } }
                result == FreeUpResult.FREED
            }
            val left = books.size - freed.size
            toasts.show(
                Toast(
                    if (left == 0) R.string.toast_freed_all else R.string.toast_freed_some,
                    text = fileSize(context, freed.sumOf { it.bytes }),
                    icon = R.drawable.ic_device_mobile
                )
            )
        } finally {
            freeingUp.value = false
        }
    }

    /**
     * Marks a book finished or not, through the player when it is loaded there. The stats follow either way, so Undo
     * also takes the book back out of "finished this year".
     */
    suspend fun setBookFinished(
        bookId: String,
        finished: Boolean
    ) = setBookFinished(bookId, finished, keepPlace = false)

    /** Undo of [setBookFinished]: [finished] as it was, at the place it was. */
    suspend fun restoreBook(bookId: String, finished: Boolean, positionMs: Long) {
        setBookFinished(bookId, finished, keepPlace = true)
        if (!backToPlace(bookId, positionMs)) db.books().setPosition(bookId, positionMs)
    }

    /** Where the listener is in a book, whether it is loaded or not. */
    suspend fun bookPlace(bookId: String): Long =
        if (engine.loadedId() == bookId) engine.position() else db.books().get(bookId)?.positionMs ?: 0L

    private suspend fun setBookFinished(bookId: String, finished: Boolean, keepPlace: Boolean) {
        if (engine.setFinished(bookId, finished, keepPlace)) return
        val place = db.books().get(bookId)?.positionMs ?: 0L
        editor.setFinished(bookId, finished, keepPlace)
        if (finished) engine.recordFinishedByHand(bookId, place) else engine.recordUnfinishedByHand(bookId)
    }

    /** Moves the player back to [positionMs] if [id] is loaded there and not playing on. False when it isn't loaded. */
    private fun backToPlace(id: String, positionMs: Long): Boolean {
        if (engine.loadedId() != id) return false
        val moved = abs(engine.position() - positionMs) > PLACE_MOVED_MS
        if (moved && engine.state.value?.isPlaying != true) engine.seekTo(positionMs)
        return true
    }

    /** Marks an episode played or unplayed, through the player when it is loaded there. */
    suspend fun setEpisodePlayed(episodeId: String, played: Boolean) {
        if (!engine.setFinished(episodeId, played)) podcasts.setPlayed(episodeId, played)
    }

    /** Undo of [setEpisodePlayed]: the episode exactly as it was, with its place. */
    suspend fun restoreEpisode(before: Episode) {
        engine.setFinished(before.id, before.played, keepPlace = true)
        if (!backToPlace(before.id, before.positionMs)) podcasts.restorePlace(before)
    }

    /** What the home-screen widget shows now: the item loaded, or else the last one played. */
    suspend fun widgetInfoNow(): WidgetInfo = widgetInfo(engine.state.value, settings.playbackNow())

    private suspend fun widgetInfo(now: NowPlaying?, prefs: PlaybackPrefs): WidgetInfo {
        val item = now?.item ?: listening.lastPlayableId()?.let { listening.observe(it).first() }
        return WidgetInfo.of(
            item,
            playing = now?.isPlaying == true,
            sleepOn = now != null && now.sleepMode != SleepTimerMode.Off,
            skipBackSec = prefs.skipBackSec,
            skipForwardSec = prefs.skipForwardSec
        )
    }

    /**
     * Redraws the widget when what it shows changes. Started once a widget is placed (or at app start when one
     * is), so an app without widgets never creates the player just for this.
     */
    fun startWidgetWatcher() {
        if (widgetWatcherStarted) return
        widgetWatcherStarted = true
        widgetWatcher = appScope.launch {
            combine(engine.state, settings.playback) { now, prefs -> now to prefs }
                .map { (now, prefs) -> widgetInfo(now, prefs) }
                .distinctUntilChanged()
                .collect { WidgetRenderer.update(context, it) }
        }
    }

    private var widgetWatcher: Job? = null

    /** The last widget was removed: nothing is left to redraw. */
    fun stopWidgetWatcher() {
        widgetWatcher?.cancel()
        widgetWatcher = null
        widgetWatcherStarted = false
    }

    private companion object {
        const val BACKUP_DEBOUNCE_MS = 2_000L

        /** A place this close to where the player is counts as the same place. */
        const val PLACE_MOVED_MS = 2_000L
        const val INITIAL_SETTINGS_WAIT_MS = 2_000L
        const val KEY_BACKUP_FINGERPRINT = "library_fingerprint"
        const val TAG = "Audiobook"
    }
}

/** What a widget tap asks the app to show. */
enum class PlayerRequest { PLAYER, SLEEP_TIMER }
