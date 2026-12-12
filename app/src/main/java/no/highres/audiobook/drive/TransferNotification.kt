package no.highres.audiobook.drive

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import no.highres.audiobook.R

/** The quiet notification Android requires while a long upload or download runs. */
object TransferNotification {
    private const val CHANNEL = "drive-transfers"

    fun foregroundInfo(context: Context, id: Int, title: String, fraction: Float): ForegroundInfo {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.channel_drive),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_cloud_upload)
            .setContentTitle(title)
            .setProgress(100, (fraction * 100).toInt(), fraction <= 0f)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, n)
        }
    }

    /** Moves the notification's bar along as a transfer runs, at most every 2 %, so it is never stuck at zero. */
    class Progress(private val worker: CoroutineWorker, private val notificationId: Int, private val title: String) {
        private var shown = -1

        fun report(fraction: Float) {
            val pct = (fraction * 100).toInt().coerceIn(0, 100)
            if (pct < shown + 2) return
            shown = pct
            runCatching {
                worker.setForegroundAsync(
                    foregroundInfo(worker.applicationContext, notificationId, title, fraction)
                )
            }
        }
    }
}
