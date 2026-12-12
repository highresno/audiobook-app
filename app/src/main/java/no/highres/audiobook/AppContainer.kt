package no.highres.audiobook

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.BookEditor
import no.highres.audiobook.data.Bookmarks
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.drive.DriveAuth
import no.highres.audiobook.drive.DriveSync
import no.highres.audiobook.drive.backupTriggers
import no.highres.audiobook.importer.BookImporter
import no.highres.audiobook.importer.ImportController
import no.highres.audiobook.importer.ImportService
import no.highres.audiobook.metadata.MetadataSearch
import no.highres.audiobook.player.ListeningStore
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
import no.highres.audiobook.ui.components.Toaster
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
    val drive: DriveSync by lazy { DriveSync(context, db, settings, DriveAuth(context), appScope) }
    val importer: BookImporter by lazy { BookImporter(context, db.books()) }
    val editor: BookEditor by lazy { BookEditor(context, db.books()) }
    val metadata: MetadataSearch by lazy { MetadataSearch() }
    val imports: ImportController by lazy {
        ImportController(importer, appScope, keepAlive = {
            ImportService.start(context)
        }) { bookId -> appScope.launch { drive.enqueueUpload(bookId) } }
    }
    val listening: ListeningStore by lazy { ListeningStore(db.books(), db.podcasts()) }
    val podcasts: Podcasts by lazy { Podcasts(context, db.podcasts(), appScope) }
    val upNext: UpNext by lazy { UpNext(db.queue()) }
    val bookmarks: Bookmarks by lazy { Bookmarks(db) }

    /** Resume when connected. Null before Android 13, which the You tab then leaves out. */
    val autoResume: AutoResume? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) AutoResume(context, settings) else null
    }
    private val engineLazy = lazy {
        PlaybackEngine(
            context,
            listening,
            appScope,
            PlaybackSettings(),
            upNext,
            SessionRecorder(db.sessions(), appScope),
            // A pause sends the place you stopped to the Drive backup a few minutes later.
            onPaused = { appScope.launch { if (settings.driveNow().connected) drive.scheduleBackup() } }
        ).also { engine ->
            // Skip intervals and smart rewind follow the You tab at once.
            appScope.launch { settings.playback.collect { engine.settings = PlaybackSettings.from(it) } }
        }
    }
    val engine: PlaybackEngine by engineLazy
    val updater: Updater by lazy {
        // Never restart the app for an update in the middle of listening, an import or connecting to Drive.
        Updater(context, settings, appScope) {
            (engineLazy.isInitialized() && engine.state.value?.isPlaying == true) ||
                imports.isRunning() ||
                drive.connectState.value is ConnectState.Working
        }
    }

    /** Backs up library.json a few minutes after books, chapters, bookmarks or followed podcasts change. */
    fun startLibraryBackupWatcher() {
        appScope.launch {
            combine(
                db.books().observeBackupKey(),
                db.books().observeChapterKey(),
                db.bookmarks().observeChangeKey(),
                db.podcasts().observeBackupKey()
            ) { b, ch, m, p -> listOf(b, ch, m, p) }
                // The You tab's choices go into library.json too.
                .combine(settings.playback) { library, prefs -> library to prefs }
                .combine(settings.drive.map { it.wifiOnly }.distinctUntilChanged()) { a, wifi -> a to wifi }
                .backupTriggers(BACKUP_DEBOUNCE_MS)
                .collect { if (settings.driveNow().connected) drive.scheduleBackup() }
        }
    }

    /** Set by the widget's taps (open the player, or its sleep timer); the app shell acts on it and clears it. */
    val playerRequest = MutableStateFlow<PlayerRequest?>(null)

    private var widgetWatcherStarted = false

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
        appScope.launch {
            combine(engine.state, settings.playback) { now, prefs -> now to prefs }
                .map { (now, prefs) -> widgetInfo(now, prefs) }
                .distinctUntilChanged()
                .collect { WidgetRenderer.update(context, it) }
        }
    }

    private companion object {
        const val BACKUP_DEBOUNCE_MS = 2_000L
        const val TAG = "Audiobook"
    }
}

/** What a widget tap asks the app to show. */
enum class PlayerRequest { PLAYER, SLEEP_TIMER }
