package no.highres.audiobook.ui.drive

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.drive.ConnectFailure
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.drive.DriveAccess
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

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
            is DriveAccess.Failed -> drive.connectFailed(access.kind, access.detail)
            is DriveAccess.NeedsUser -> drive.connectFailed(ConnectFailure.CANCELLED)
        }
    }

    // When Google's screen was opened, to tell a real "not now" from a screen that closed by itself.
    val launchedAt = remember { longArrayOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            finish(drive.auth.fromIntent(result.data))
            return@rememberLauncherForActivityResult
        }
        // Google's screen closed without a yes. Its result says INTERNAL_ERROR (8) both when the listener backed
        // out and when Google refused the app, so how long the screen stayed open is the better clue.
        val reason = result.data?.let { drive.auth.fromIntent(it) }
        val shownFor = SystemClock.elapsedRealtime() - launchedAt[0]
        val detail = listOfNotNull(
            (reason as? DriveAccess.Failed)?.detail,
            "screen open %.1f s".format(Locale.ROOT, shownFor / 1000.0)
        ).joinToString(", ")
        when {
            reason is DriveAccess.Granted -> finish(reason)

            reason is DriveAccess.Failed && reason.kind in REAL_REASONS -> drive.connectFailed(reason.kind, detail)

            // Nobody answers Google's screen this fast: it closed itself, which is what a Google Cloud setup
            // problem looks like (no Android OAuth client for this signing key, or the account isn't allowed).
            shownFor < CLOSED_BY_ITSELF_MS -> drive.connectFailed(ConnectFailure.SETUP, detail)

            // Backing out of Google's screen is a cancel, not an error.
            else -> drive.connectFailed(ConnectFailure.CANCELLED, detail)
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
                is DriveAccess.NeedsUser -> {
                    launchedAt[0] = SystemClock.elapsedRealtime()
                    launcher.launch(IntentSenderRequest.Builder(access.intent.intentSender).build())
                }

                else -> finish(access)
            }
        }
    }
}

/** Google's screen answering "cancelled" sooner than this was never seen by the listener. */
private const val CLOSED_BY_ITSELF_MS = 1_500L

/** Reasons in a closed screen's result that say more than "it closed": no network, or a setup Google rejected. */
private val REAL_REASONS = setOf(ConnectFailure.NETWORK, ConnectFailure.SETUP)

/** Advice that fits why connecting failed. */
@StringRes
fun connectFailedText(reason: ConnectFailure): Int = when (reason) {
    ConnectFailure.CANCELLED -> R.string.connect_failed_cancelled
    ConnectFailure.NETWORK -> R.string.connect_failed
    ConnectFailure.SETUP -> R.string.connect_failed_setup
    ConnectFailure.UNREADABLE_LIBRARY -> R.string.connect_failed_library
    ConnectFailure.OTHER -> R.string.connect_failed_other
}

/**
 * Why connecting failed: calm advice in the warning colour, and Google's own reason below it in small muted text,
 * so a setup problem can be traced without a cable.
 */
@Composable
fun ConnectFailedNote(failed: ConnectState.Failed, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s1)) {
        Text(
            stringResource(connectFailedText(failed.reason)),
            style = Theme.type.caption,
            color = Theme.colors.warning,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth()
        )
        failed.detail?.let {
            Text(
                stringResource(R.string.connect_failed_detail, it),
                style = Theme.type.caption,
                color = Theme.colors.textMuted,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
