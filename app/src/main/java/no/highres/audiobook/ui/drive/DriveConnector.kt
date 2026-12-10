package no.highres.audiobook.ui.drive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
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
            is DriveAccess.Failed -> drive.connectFailed(access.message)
            is DriveAccess.NeedsUser -> drive.connectFailed("Google did not finish")
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        finish(drive.auth.fromIntent(result.data))
    }

    return DriveConnector(state) {
        if (state is ConnectState.Working) return@DriveConnector
        drive.connectStarted()
        scope.launch {
            when (val access = drive.auth.authorize()) {
                is DriveAccess.NeedsUser -> launcher.launch(
                    IntentSenderRequest.Builder(access.intent.intentSender).build()
                )

                else -> finish(access)
            }
        }
    }
}
