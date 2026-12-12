package no.highres.audiobook

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.BookEditor
import no.highres.audiobook.drive.DriveAuth
import no.highres.audiobook.drive.DriveSync
import no.highres.audiobook.importer.BookImporter
import no.highres.audiobook.importer.ImportController
import no.highres.audiobook.metadata.MetadataSearch
import no.highres.audiobook.player.PlaybackEngine
import no.highres.audiobook.player.PlaybackSettings
import no.highres.audiobook.settings.AppSettings
import no.highres.audiobook.update.Updater

/** Manual dependency container. One instance per process, created in [AudiobookApp]. */
class AppContainer(val context: Context) {
    /** Main-thread scope for app-lifetime work. Room switches to its own threads. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val db: AppDatabase by lazy { AppDatabase.create(context) }
    val settings: AppSettings by lazy { AppSettings(context) }
    val drive: DriveSync by lazy { DriveSync(context, db, settings, DriveAuth(context), appScope) }
    val importer: BookImporter by lazy { BookImporter(context, db.books()) }
    val editor: BookEditor by lazy { BookEditor(context, db.books()) }
    val metadata: MetadataSearch by lazy { MetadataSearch() }
    val imports: ImportController by lazy {
        ImportController(importer, appScope) { bookId -> appScope.launch { drive.enqueueUpload(bookId) } }
    }
    private val engineLazy = lazy { PlaybackEngine(context, db.books(), appScope, PlaybackSettings()) }
    val engine: PlaybackEngine by engineLazy
    val updater: Updater by lazy {
        // Never restart the app for an update in the middle of listening.
        Updater(context, settings, appScope) { engineLazy.isInitialized() && engine.state.value?.isPlaying == true }
    }

    /** Backs up library.json a few minutes after books or bookmarks change. */
    @OptIn(FlowPreview::class)
    fun startLibraryBackupWatcher() {
        appScope.launch {
            combine(db.books().observeAll(), db.bookmarks().observeChangeKey()) { b, m -> b to m }
                .drop(1)
                .debounce(BACKUP_DEBOUNCE_MS)
                .collect { if (settings.driveNow().connected) drive.scheduleBackup() }
        }
    }

    private companion object {
        const val BACKUP_DEBOUNCE_MS = 2_000L
    }
}
