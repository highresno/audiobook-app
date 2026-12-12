package no.highres.audiobook.ui.drive

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.drive.ConnectFailure
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.drive.DriveAccess
import no.highres.audiobook.ui.LocalContainer

class DriveConnector(val state: ConnectState, val connect: () -> Unit)

/**
 * Runs Google's consent dialog when needed. The rest (folder, restore, queuing uploads) runs in the app scope,
 * so it finishes even if this screen goes away.
 */
@Composable
fun rememberDriveConnector(): DriveConnector {
    val container = LocalContainer.current
    val drive = container.drive
    val scope = rememberCoroutineScope()
    val state by drive.connectState.collectAsState()

    fun finish(access: DriveAccess) {
        when (access) {
            is DriveAccess.Granted -> drive.finishConnect()
            is DriveAccess.Failed -> drive.connectFailed(access.kind)
            is DriveAccess.NeedsUser -> drive.connectFailed(ConnectFailure.CANCELLED)
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        // Backing out of Google's screen is a cancel, not an error.
        if (result.resultCode != Activity.RESULT_OK) {
            drive.connectFailed(ConnectFailure.CANCELLED)
        } else {
            finish(drive.auth.fromIntent(result.data))
        }
    }

    return DriveConnector(state) {
        if (state is ConnectState.Working) return@DriveConnector
        drive.connectStarted()
        scope.launch {
            val access = try {
                drive.auth.authorize()
            } catch (e: CancellationException) {
                // The screen closed before Google answered: don't leave every Connect button stuck on "Connecting".
                drive.connectFailed(ConnectFailure.CANCELLED)
                throw e
            }
            when (access) {
                is DriveAccess.NeedsUser -> launcher.launch(
                    IntentSenderRequest.Builder(access.intent.intentSender).build()
                )

                else -> finish(access)
            }
        }
    }
}

/** Advice that fits why connecting failed. */
@StringRes
fun connectFailedText(reason: ConnectFailure): Int = when (reason) {
    ConnectFailure.CANCELLED -> R.string.connect_failed_cancelled
    ConnectFailure.NETWORK -> R.string.connect_failed
    ConnectFailure.SETUP -> R.string.connect_failed_setup
    ConnectFailure.UNREADABLE_LIBRARY -> R.string.connect_failed_library
    ConnectFailure.OTHER -> R.string.connect_failed_other
}
