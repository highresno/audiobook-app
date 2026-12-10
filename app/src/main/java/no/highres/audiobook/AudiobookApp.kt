package no.highres.audiobook

import android.app.Application
import kotlinx.coroutines.launch

class AudiobookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.startLibraryBackupWatcher()
        container.appScope.launch { container.drive.requeuePending() }
    }
}
