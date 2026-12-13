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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.drive.DriveProblem
import no.highres.audiobook.settings.DriveSettings
import no.highres.audiobook.stats.Stats
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.Group
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.ToggleRow
import no.highres.audiobook.ui.drive.connectFailedText
import no.highres.audiobook.ui.drive.rememberDriveConnector
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

@Composable
fun YouScreen(onOpenPlayer: () -> Unit) {
    val container = LocalContainer.current
    val drive by container.settings.drive.collectAsState(initial = DriveSettings())
    val connector = rememberDriveConnector()
    val scope = rememberCoroutineScope()
    val c = Theme.colors
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.tab_you),
            style = Theme.type.titleLg,
            color = c.text,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s4)
        )
        val since = remember { System.currentTimeMillis() - STATS_DAYS * DAY_MS }
        // Recomputed when listening is saved and when the day changes, so "today" is never yesterday.
        val stats by remember {
            // Worked out off the main thread: a year of listening is thousands of rows, saved every few seconds.
            combine(container.db.sessions().observeSince(since), dayChanges()) { sessions, _ ->
                Stats.compute(sessions, System.currentTimeMillis(), ZoneId.systemDefault())
            }.conflate().flowOn(Dispatchers.Default).distinctUntilChanged()
        }.collectAsState(initial = null)
        stats?.let { StatsSection(it) }
        val history = rememberHistory(limit = YOU_HISTORY_LIMIT)
        if (!history.isNullOrEmpty()) {
            SectionTitle(stringResource(R.string.history))
            Group { HistoryRows(history, showTitle = true, onWentBack = onOpenPlayer) }
        }
        SectionTitle(stringResource(R.string.google_drive))
        Group {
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
                    drive.problem?.let { problem ->
                        // Calm warning colour, never red: nothing is lost, the books stay on the phone.
                        ListRow(
                            title = stringResource(
                                if (problem == DriveProblem.FULL) R.string.drive_full else R.string.drive_no_access
                            ),
                            subtitle = stringResource(
                                if (problem ==
                                    DriveProblem.FULL
                                ) {
                                    R.string.drive_full_hint
                                } else {
                                    R.string.drive_no_access_hint
                                }
                            ),
                            icon = R.drawable.ic_alert_triangle,
                            titleColor = c.warning,
                            onClick = { container.appScope.launch { container.drive.retryFailedUploads() } }
                        ) {
                            Text(stringResource(R.string.retry), style = Theme.type.label, color = c.accent)
                        }
                    }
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
            }
            ToggleRow(
                title = stringResource(R.string.wifi_only),
                hint = stringResource(R.string.wifi_only_hint),
                checked = drive.wifiOnly,
                icon = R.drawable.ic_wifi
            ) { v -> scope.launch { container.drive.setWifiOnly(v) } }
        }
        if (confirmDisconnect) {
            Sheet(onDismiss = { confirmDisconnect = false }, title = stringResource(R.string.disconnect_drive_title)) {
                Text(
                    stringResource(R.string.disconnect_drive_body),
                    style = Theme.type.body,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
                )
                ListRow(
                    stringResource(R.string.disconnect),
                    icon = R.drawable.ic_cloud_off,
                    titleColor = c.danger,
                    onClick = {
                        confirmDisconnect = false
                        container.appScope.launch { container.drive.disconnect() }
                    }
                )
                ListRow(stringResource(R.string.cancel), onClick = { confirmDisconnect = false })
            }
        }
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
                // A failed connect can simply be tried again: a calm note, not an alarm.
                color = c.warning,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
        }
        Text(
            stringResource(R.string.drive_scope_hint),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
        )
        PlaybackSection()
        PodcastsSection()
        ResumeSection()
        AppearanceSection()
        UpdatesSection()
    }
}

/** A section heading on the You tab, with room above it. */
@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        // A quiet label over its group, as in the prototype: the groups carry the structure, not loud headings.
        style = Theme.type.small.copy(fontWeight = FontWeight.Medium),
        color = Theme.colors.textMuted,
        modifier = Modifier
            .padding(start = Space.s5, end = Space.s5, top = Space.s8, bottom = Space.s2)
            .semantics { heading() }
    )
}

private const val STATS_DAYS = 400L
private const val DAY_MS = 24 * 60 * 60 * 1000L
private const val YOU_HISTORY_LIMIT = 4

/** Emits today's date, and again each time the day changes. */
private fun dayChanges(): Flow<LocalDate> = flow {
    while (true) {
        emit(LocalDate.now())
        delay(DAY_CHECK_MS)
    }
}.distinctUntilChanged()

private const val DAY_CHECK_MS = 60_000L
