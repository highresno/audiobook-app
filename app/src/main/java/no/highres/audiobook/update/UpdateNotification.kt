package no.highres.audiobook.update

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
import androidx.core.content.edit
import no.highres.audiobook.MainActivity
import no.highres.audiobook.R

/** "Update ready" notification. Tapping it opens the app, which shows Android's install dialog. */
object UpdateNotification {
    private const val CHANNEL = "app-updates"
    private const val ID = 4100
    const val ACTION_INSTALL = "no.highres.audiobook.action.INSTALL_UPDATE"
    private const val EXTRA_TOKEN = "no.highres.audiobook.extra.UPDATE_TOKEN"
    private const val PREFS = "update-notification"
    private const val KEY_TOKEN = "token"

    /**
     * A random secret kept in the app's own storage. Only the notification's intent carries it, so another app that
     * starts the main screen with [ACTION_INSTALL] can't make it install an update.
     */
    private fun token(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_TOKEN, null)?.let { return it }
        val fresh = java.util.UUID.randomUUID().toString()
        prefs.edit { putString(KEY_TOKEN, fresh) }
        return fresh
    }

    /** True only for the intent this app's own "Update ready" notification sent. */
    fun isOwnInstallIntent(context: Context, intent: Intent?): Boolean =
        intent?.action == ACTION_INSTALL && intent.getStringExtra(EXTRA_TOKEN) == token(context)

    fun showReady(context: Context, versionName: String) {
        // Before Android 13 there is no such permission to ask for: notifications are allowed by default. Checking it
        // there would always say "denied" and the update note would never show.
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.channel_updates),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val open = Intent(context, MainActivity::class.java)
            .setAction(ACTION_INSTALL)
            .putExtra(EXTRA_TOKEN, token(context))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(
            context,
            ID,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.getString(R.string.update_ready_title, versionName))
            .setContentText(context.getString(R.string.update_ready_text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        nm.notify(ID, n)
    }

    fun clear(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }
}
