package no.highres.audiobook.importer

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.R
import no.highres.audiobook.drive.TransferNotification

/**
 * Keeps the app alive while a book is copied in, so leaving the app during a long import does not let Android
 * stop it half-way. The copy itself runs in [ImportController]; this only shows its progress and stops when it
 * ends.
 */
class ImportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = getString(R.string.importing_title)
        val first = TransferNotification.notification(this, title, 0f, TransferNotification.Direction.Import)
        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        val started = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, first, type) }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (watcher == null) {
            val imports = (application as AudiobookApp).container.imports
            watcher = scope.launch {
                imports.state
                    .map { (it as? ImportState.Copying)?.let { c -> (c.progress * PERCENT).toInt() } }
                    .distinctUntilChanged()
                    .collect { pct ->
                        if (pct == null) {
                            ServiceCompat.stopForeground(this@ImportService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        } else {
                            val n = TransferNotification.notification(
                                this@ImportService,
                                title,
                                pct / PERCENT.toFloat(),
                                TransferNotification.Direction.Import
                            )
                            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n)
                        }
                    }
            }
        }
        // If Android ever stops the process, the half-copied book is cleaned up at the next start.
        return START_NOT_STICKY
    }

    /**
     * Android 15 limits how long a data-sync service may run each day. When the limit is reached the service must
     * stop at once or the app is closed; the copy itself goes on in the app as long as Android lets it.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 0x1A0B
        private const val PERCENT = 100

        /** Called right after the user picks files, while the app is on screen, which Android allows. */
        fun start(context: Context) {
            // Imports start from a tap, with the app on screen, so a plain start is allowed and the service then
            // asks to stay in the foreground itself. Started this way, a refused startForeground (Android 15's
            // daily dataSync limit, background rules) just stops the service; after startForegroundService it
            // would crash the app. The import itself runs either way.
            runCatching { context.startService(Intent(context, ImportService::class.java)) }
        }
    }
}
