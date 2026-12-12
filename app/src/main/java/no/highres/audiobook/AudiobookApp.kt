package no.highres.audiobook

import android.app.Application
import kotlinx.coroutines.launch
import no.highres.audiobook.update.UpdateWorker

class AudiobookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.startLibraryBackupWatcher()
        container.appScope.launch { container.drive.requeuePending() }
        container.appScope.launch {
            container.podcasts.requeueDownloads()
            container.podcasts.ensurePeriodicRefresh()
            container.upNext.removeGone()
        }
        if (container.updater.enabled) {
            UpdateWorker.schedule(this)
            container.appScope.launch { container.updater.check(userAsked = false) }
        }
    }
}
