package no.highres.audiobook

import android.app.Application
import kotlinx.coroutines.launch
import no.highres.audiobook.podcast.PlayedDownloadsWorker
import no.highres.audiobook.update.UpdateWorker
import no.highres.audiobook.widget.WidgetRenderer

class AudiobookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.preloadPlaybackSettings()
        container.startLibraryBackupWatcher()
        if (WidgetRenderer.placedIds(this).isNotEmpty()) container.startWidgetWatcher()
        container.appScope.launch { container.drive.requeuePending() }
        // "Remove played downloads": the daily cleanup follows the setting.
        container.appScope.launch {
            container.settings.removePlayedAfterDays.collect { PlayedDownloadsWorker.schedule(this@AudiobookApp, it) }
        }
        container.appScope.launch {
            container.podcasts.requeueDownloads()
            container.podcasts.ensurePeriodicRefresh()
            container.upNext.removeGone()
            // Stats look back a year; keep two, then let old listening go.
            container.db.sessions().deleteBefore(System.currentTimeMillis() - KEEP_SESSIONS_MS)
        }
        // Genres for Automatic ambience, for books imported before genres were kept. One lookup at a time.
        container.appScope.launch { container.genreFill.fillAll() }
        if (container.updater.enabled) {
            UpdateWorker.schedule(this)
            container.appScope.launch { container.updater.check(userAsked = false) }
        }
    }

    private companion object {
        const val KEEP_SESSIONS_MS = 2 * 365 * 24 * 60 * 60 * 1000L
    }
}
