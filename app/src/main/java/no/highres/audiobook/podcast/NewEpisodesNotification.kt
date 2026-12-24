package no.highres.audiobook.podcast

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import no.highres.audiobook.MainActivity
import no.highres.audiobook.R
import no.highres.audiobook.data.Podcast

/** "New episodes" for a podcast whose alerts are on. One notification per podcast; tapping it opens the podcast. */
object NewEpisodesNotification {
    private const val CHANNEL = "new-episodes"

    fun show(context: Context, podcast: Podcast, titles: List<String>) {
        if (titles.isEmpty()) return
        // Before Android 13 notifications need no permission.
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.channel_new_episodes),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val id = notificationId(podcast.id)
        val open = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_PODCAST)
            .putExtra(MainActivity.EXTRA_PODCAST_ID, podcast.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(
            context,
            id,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = if (titles.size == 1) {
            titles.single()
        } else {
            context.resources.getQuantityString(R.plurals.new_episodes_alert, titles.size, titles.size)
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(podcast.shownTitle)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(titles.take(MAX_LINES).joinToString("\n")))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        nm.notify(id, n)
    }

    /** Stable per podcast, and away from the app's other notification ids. */
    private fun notificationId(podcastId: String): Int = BASE_ID + (podcastId.hashCode() and ID_MASK)

    private const val BASE_ID = 0x10000
    private const val ID_MASK = 0xFFFF
    private const val MAX_LINES = 5
}
