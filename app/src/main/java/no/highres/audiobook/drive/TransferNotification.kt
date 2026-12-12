package no.highres.audiobook.drive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import kotlinx.coroutines.CancellationException
import no.highres.audiobook.R

/** The quiet notification Android requires while a long upload, download or import runs. */
object TransferNotification {
    private const val CHANNEL = "drive-transfers"
    private const val TAG = "Audiobook"

    /** Which way the bytes go: picks the notification's icon. */
    enum class Direction(@param:DrawableRes val icon: Int) {
        Upload(R.drawable.ic_cloud_upload),
        Download(R.drawable.ic_cloud_download),
        Import(R.drawable.ic_download)
    }

    fun notification(context: Context, title: String, fraction: Float, direction: Direction): Notification {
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
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(direction.icon)
            .setContentTitle(title)
            .setProgress(100, (fraction * 100).toInt(), fraction <= 0f)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    fun foregroundInfo(
        context: Context,
        id: Int,
        title: String,
        fraction: Float,
        direction: Direction
    ): ForegroundInfo {
        val n = notification(context, title, fraction, direction)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, n)
        }
    }

    /**
     * Makes a worker a foreground job. Android 12+ refuses this when the app is in the background; the work then
     * still runs as a normal job, so only log it.
     */
    suspend fun goForeground(worker: CoroutineWorker, id: Int, title: String, direction: Direction) {
        try {
            worker.setForeground(foregroundInfo(worker.applicationContext, id, title, 0f, direction))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not show the transfer notification; continuing as a background job", e)
        }
    }

    /** Moves the notification's bar along as a transfer runs, at most every 2 %, so it is never stuck at zero. */
    class Progress(
        private val worker: CoroutineWorker,
        private val notificationId: Int,
        private val title: String,
        private val direction: Direction
    ) {
        private var shown = -1

        fun report(fraction: Float) {
            val pct = (fraction * 100).toInt().coerceIn(0, 100)
            if (pct < shown + 2) return
            shown = pct
            runCatching {
                worker.setForegroundAsync(
                    foregroundInfo(worker.applicationContext, notificationId, title, fraction, direction)
                )
            }
        }
    }
}
