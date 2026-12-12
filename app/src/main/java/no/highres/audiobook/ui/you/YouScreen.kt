package no.highres.audiobook.ui.you

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.settings.DriveSettings
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.ToggleRow
import no.highres.audiobook.ui.drive.connectFailedText
import no.highres.audiobook.ui.drive.rememberDriveConnector
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

@Composable
fun YouScreen() {
    val container = LocalContainer.current
    val drive by container.settings.drive.collectAsState(initial = DriveSettings())
    val connector = rememberDriveConnector()
    val scope = rememberCoroutineScope()
    val c = Theme.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.tab_you),
            style = Theme.type.titleLg,
            color = c.text,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s4)
        )
        Text(
            stringResource(R.string.google_drive),
            style = Theme.type.titleSm,
            color = c.text,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
        when {
            !drive.connected || drive.needsReconnect -> ListRow(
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

            else -> {
                ListRow(
                    title = stringResource(R.string.drive_connected),
                    subtitle = drive.lastBackupAt?.let {
                        stringResource(
                            R.string.last_backup,
                            DateUtils.getRelativeTimeSpanString(it).toString()
                        )
                    } ?: stringResource(R.string.no_backup_yet),
                    icon = R.drawable.ic_cloud_check
                )
                val backingUp by remember { container.drive.backupRunning() }.collectAsState(initial = false)
                ListRow(
                    title = stringResource(if (backingUp) R.string.backing_up else R.string.back_up_now),
                    icon = R.drawable.ic_refresh,
                    onClick = if (backingUp) null else ({ container.drive.scheduleBackup(now = true) })
                )
            }
        }
        (connector.state as? ConnectState.Done)?.takeIf { it.restored > 0 }?.let {
            Text(
                pluralStringResource(R.plurals.restored_books, it.restored, it.restored),
                style = Theme.type.caption,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5)
            )
        }
        (connector.state as? ConnectState.Failed)?.let {
            Text(
                stringResource(connectFailedText(it.reason)),
                style = Theme.type.caption,
                color = c.danger,
                modifier = Modifier.padding(horizontal = Space.s5)
            )
        }
        ToggleRow(
            title = stringResource(R.string.wifi_only),
            hint = stringResource(R.string.wifi_only_hint),
            checked = drive.wifiOnly,
            icon = R.drawable.ic_wifi
        ) { v -> scope.launch { container.drive.setWifiOnly(v) } }
        Text(
            stringResource(R.string.drive_scope_hint),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
        )
        UpdatesSection()
    }
}
