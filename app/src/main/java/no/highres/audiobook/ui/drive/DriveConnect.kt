package no.highres.audiobook.ui.drive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import no.highres.audiobook.drive.DriveAccess
import no.highres.audiobook.ui.LocalContainer

/** State of a "Connect Google Drive" attempt, for buttons and messages. */
sealed interface ConnectState {
    data object Idle : ConnectState

    data object Working : ConnectState

    data class Done(val restored: Int) : ConnectState

    data class Failed(val message: String) : ConnectState
}

class DriveConnector(val state: ConnectState, val connect: () -> Unit)

/** Runs Google's consent dialog when needed, then sets up the Lydbøker folder and restores the library. */
@Composable
fun rememberDriveConnector(): DriveConnector {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<ConnectState>(ConnectState.Idle) }

    fun finish(access: DriveAccess) {
        state = when (access) {
            is DriveAccess.Granted -> {
                scope.launch {
                    state = try {
                        ConnectState.Done(container.drive.onConnected())
                    } catch (e: Exception) {
                        ConnectState.Failed(e.message ?: e.javaClass.simpleName)
                    }
                }
                ConnectState.Working
            }

            is DriveAccess.Failed -> ConnectState.Failed(access.message)

            is DriveAccess.NeedsUser -> ConnectState.Failed("Google did not finish")
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        finish(container.drive.auth.fromIntent(result.data))
    }

    return DriveConnector(state) {
        state = ConnectState.Working
        scope.launch {
            when (val access = container.drive.auth.authorize()) {
                is DriveAccess.NeedsUser -> launcher.launch(
                    IntentSenderRequest.Builder(access.intent.intentSender).build()
                )

                else -> finish(access)
            }
        }
    }
}
