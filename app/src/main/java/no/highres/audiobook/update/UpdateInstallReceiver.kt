package no.highres.audiobook.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import no.highres.audiobook.AudiobookApp

/** Receives the result of an install session from Android. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as AudiobookApp).container.updater
        val version = intent.getIntExtra(EXTRA_VERSION, 0)
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                updater.onNeedsConfirmation(
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                )

            PackageInstaller.STATUS_SUCCESS -> Unit

            PackageInstaller.STATUS_FAILURE_ABORTED -> updater.onCancelled()

            PackageInstaller.STATUS_FAILURE_INVALID,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            PackageInstaller.STATUS_FAILURE_CONFLICT -> updater.onFailed(version, broken = true)

            else -> updater.onFailed(version, broken = false)
        }
    }

    companion object {
        const val EXTRA_VERSION = "no.highres.audiobook.update.VERSION"
    }
}
