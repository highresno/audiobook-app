package no.highres.audiobook

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.BookEditor
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.drive.DriveAuth
import no.highres.audiobook.drive.DriveSync
import no.highres.audiobook.importer.BookImporter
import no.highres.audiobook.importer.ImportController
import no.highres.audiobook.metadata.MetadataSearch
import no.highres.audiobook.player.ListeningStore
import no.highres.audiobook.player.PlaybackEngine
import no.highres.audiobook.player.PlaybackSettings
import no.highres.audiobook.player.SessionRecorder
import no.highres.audiobook.player.UpNext
import no.highres.audiobook.podcast.Podcasts
import no.highres.audiobook.resume.AutoResume
import no.highres.audiobook.settings.AppSettings
import no.highres.audiobook.update.Updater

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
    val settings: AppSettings by lazy { AppSettings(context) }
    val drive: DriveSync by lazy { DriveSync(context, db, settings, DriveAuth(context), appScope) }
    val importer: BookImporter by lazy { BookImporter(context, db.books()) }
    val editor: BookEditor by lazy { BookEditor(context, db.books()) }
    val metadata: MetadataSearch by lazy { MetadataSearch() }
    val imports: ImportController by lazy {
        ImportController(importer, appScope) { bookId -> appScope.launch { drive.enqueueUpload(bookId) } }
    }
    val listening: ListeningStore by lazy { ListeningStore(db.books(), db.podcasts()) }
    val podcasts: Podcasts by lazy { Podcasts(context, db.podcasts(), appScope) }
    val upNext: UpNext by lazy { UpNext(db.queue()) }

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
            SessionRecorder(db.sessions(), appScope)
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
    @OptIn(FlowPreview::class)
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
                .drop(1)
                .debounce(BACKUP_DEBOUNCE_MS)
                .collect { if (settings.driveNow().connected) drive.scheduleBackup() }
        }
    }

    private companion object {
        const val BACKUP_DEBOUNCE_MS = 2_000L
        const val TAG = "Audiobook"
    }
}
