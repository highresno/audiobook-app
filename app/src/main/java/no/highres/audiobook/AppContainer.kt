package no.highres.audiobook

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.BookEditor
import no.highres.audiobook.importer.BookImporter
import no.highres.audiobook.importer.ImportController
import no.highres.audiobook.metadata.MetadataSearch
import no.highres.audiobook.player.PlaybackEngine
import no.highres.audiobook.player.PlaybackSettings

/** Manual dependency container. One instance per process, created in [AudiobookApp]. */
class AppContainer(val context: Context) {
    /** Main-thread scope for app-lifetime work. Room switches to its own threads. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val db: AppDatabase by lazy { AppDatabase.create(context) }
    val importer: BookImporter by lazy { BookImporter(context, db.books()) }
    val editor: BookEditor by lazy { BookEditor(context, db.books()) }
    val metadata: MetadataSearch by lazy { MetadataSearch() }
    val imports: ImportController by lazy { ImportController(importer, appScope) }
    val engine: PlaybackEngine by lazy { PlaybackEngine(context, db.books(), appScope, PlaybackSettings()) }
}
