package no.highres.audiobook.ui.you

import android.text.format.DateUtils
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.drive.DriveProblem
import no.highres.audiobook.settings.DriveSettings
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ConfirmActions
import no.highres.audiobook.ui.components.Group
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.ToggleRow
import no.highres.audiobook.ui.drive.DriveConnector
import no.highres.audiobook.ui.drive.connectFailedText
import no.highres.audiobook.ui.drive.rememberDriveConnector
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * The You tab's Google Drive card: whether Drive is connected, when the library was last backed up, and any
 * problem that needs the listener (a full Drive), with Retry. Everything to change about Drive is in Settings.
 */
@Composable
fun DriveStatusSection() {
    val drive by LocalContainer.current.settings.drive.collectAsState(initial = DriveSettings())
    val connector = rememberDriveConnector()
    SectionTitle(stringResource(R.string.google_drive))
    Group { DriveStatusRows(drive, connector) }
    ConnectNotes(connector)
}

/** Settings' Google Drive group: the status, Back up now, Disconnect and Upload on Wi-Fi only. */
@Composable
fun DriveSettingsSection() {
    val container = LocalContainer.current
    val drive by container.settings.drive.collectAsState(initial = DriveSettings())
    val connector = rememberDriveConnector()
    val scope = rememberCoroutineScope()
    val c = Theme.colors
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    SectionTitle(stringResource(R.string.google_drive))
    Group {
        DriveStatusRows(drive, connector)
        if (drive.connected && !drive.needsReconnect) {
            val backingUp by remember { container.drive.backupRunning() }.collectAsState(initial = false)
            ListRow(
                title = stringResource(if (backingUp) R.string.backing_up else R.string.back_up_now),
                icon = R.drawable.ic_refresh,
                onClick = if (backingUp) null else ({ container.drive.scheduleBackup(now = true) })
            )
            ListRow(
                title = stringResource(R.string.disconnect_drive),
                icon = R.drawable.ic_cloud_off,
                titleColor = c.textMuted,
                onClick = { confirmDisconnect = true }
            )
        }
        ToggleRow(
            title = stringResource(R.string.wifi_only),
            hint = stringResource(R.string.wifi_only_hint),
            checked = drive.wifiOnly,
            icon = R.drawable.ic_wifi
        ) { v -> scope.launch { container.drive.setWifiOnly(v) } }
    }
    ConnectNotes(connector)
    Text(
        stringResource(R.string.drive_scope_hint),
        style = Theme.type.caption,
        color = c.textMuted,
        modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
    )
    if (confirmDisconnect) {
        Sheet(onDismiss = { confirmDisconnect = false }, title = stringResource(R.string.disconnect_drive_title)) {
            Text(
                stringResource(R.string.disconnect_drive_body),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
            ConfirmActions(
                stringResource(R.string.disconnect),
                onCancel = { confirmDisconnect = false },
                onConfirm = {
                    confirmDisconnect = false
                    container.appScope.launch { container.drive.disconnect() }
                }
            )
        }
    }
}

/** Connect (or Reconnect) when Drive isn't usable; otherwise the last backup and any problem, with Retry. */
@Composable
private fun DriveStatusRows(drive: DriveSettings, connector: DriveConnector) {
    val container = LocalContainer.current
    val c = Theme.colors
    if (!drive.connected || drive.needsReconnect) {
        ListRow(
            title = stringResource(
                when {
                    connector.state is ConnectState.Working -> R.string.connecting
                    drive.needsReconnect -> R.string.reconnect
                    else -> R.string.connect_drive
                }
            ),
            subtitle = stringResource(
                if (drive.needsReconnect) R.string.drive_needs_reconnect else R.string.drive_not_connected
            ),
            icon = R.drawable.ic_brand_google_drive,
            highlighted = true,
            onClick = connector.connect
        )
        return
    }
    ListRow(
        title = stringResource(R.string.drive_connected),
        subtitle = drive.lastBackupAt?.let {
            stringResource(R.string.last_backup, DateUtils.getRelativeTimeSpanString(it).toString())
        } ?: stringResource(R.string.no_backup_yet),
        icon = R.drawable.ic_cloud_check
    )
    drive.problem?.let { problem ->
        val (title, hint) = when (problem) {
            DriveProblem.FULL -> R.string.drive_full to R.string.drive_full_hint

            DriveProblem.NO_PERMISSION -> R.string.drive_no_access to R.string.drive_no_access_hint

            DriveProblem.UNREADABLE_LIBRARY ->
                R.string.drive_library_unreadable to
                    R.string.drive_library_unreadable_hint
        }
        // Calm warning colour, never red: nothing is lost, the books stay on the phone.
        ListRow(
            title = stringResource(title),
            subtitle = stringResource(hint),
            icon = R.drawable.ic_alert_triangle,
            titleColor = c.warning,
            onClick = { container.appScope.launch { container.drive.retryFailedUploads() } }
        ) {
            Text(stringResource(R.string.retry), style = Theme.type.label, color = c.accent)
        }
    }
}

/** What a connect just did: how many books came back, or why it failed (calm, it can simply be tried again). */
@Composable
private fun ConnectNotes(connector: DriveConnector) {
    val c = Theme.colors
    (connector.state as? ConnectState.Done)?.takeIf { it.restored > 0 }?.let {
        Text(
            pluralStringResource(R.plurals.restored_books, it.restored, it.restored),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
    }
    (connector.state as? ConnectState.Failed)?.let {
        Text(
            stringResource(connectFailedText(it.reason)),
            style = Theme.type.caption,
            color = c.warning,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
    }
}
