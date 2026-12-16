package no.highres.audiobook.ui.you

import android.content.Intent
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import no.highres.audiobook.BuildConfig
import no.highres.audiobook.R
import no.highres.audiobook.settings.UpdateSettings
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.Group
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.LocalRowInset
import no.highres.audiobook.ui.components.ToggleRow
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.update.UpdateChannel
import no.highres.audiobook.update.UpdateState

/**
 * The installed version and its update, first thing in Settings: check, download and install from here. Its
 * channel and auto-install switches sit lower down in [UpdatesSection], as they are set once.
 */
@Composable
fun UpdateCard() {
    val updater = LocalContainer.current.updater
    val context = LocalContext.current
    val state by updater.state.collectAsState()
    val c = Theme.colors
    var canInstall by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        canInstall = updater.canInstall()
        onPauseOrDispose { }
    }

    Group(Modifier.padding(top = Space.s6)) {
        val s = state
        ListRow(
            title = stringResource(R.string.version_installed, updater.installedVersion),
            subtitle = when (s) {
                UpdateState.Off -> stringResource(R.string.update_off)

                UpdateState.Idle -> stringResource(R.string.update_tap_to_check)

                UpdateState.Checking -> stringResource(R.string.update_checking)

                is UpdateState.UpToDate -> stringResource(
                    R.string.update_up_to_date,
                    DateUtils.getRelativeTimeSpanString(s.checkedAt).toString()
                )

                is UpdateState.NoReleaseYet -> stringResource(
                    R.string.update_no_release_yet,
                    DateUtils.getRelativeTimeSpanString(s.checkedAt).toString()
                )

                is UpdateState.Available -> stringResource(R.string.update_available, s.update.release.versionName)

                is UpdateState.Downloading -> stringResource(
                    R.string.update_downloading,
                    s.update.release.versionName,
                    (s.fraction * 100).toInt()
                )

                is UpdateState.Ready -> stringResource(R.string.update_ready, s.update.release.versionName)

                is UpdateState.Installing -> stringResource(R.string.update_installing, s.update.release.versionName)

                is UpdateState.Failed -> stringResource(R.string.update_failed)
            },
            icon = if (s is UpdateState.Available ||
                s is UpdateState.Ready
            ) {
                R.drawable.ic_download
            } else {
                R.drawable.ic_refresh
            },
            highlighted = s is UpdateState.Available || s is UpdateState.Ready,
            onClick = when (s) {
                UpdateState.Off, UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> null

                is UpdateState.Available -> {
                    { updater.startDownload(s.update) }
                }

                is UpdateState.Ready -> {
                    { updater.startInstall() }
                }

                is UpdateState.Failed -> {
                    {
                        val u = s.update
                        if (u != null) updater.startDownload(u) else updater.startCheck()
                    }
                }

                else -> {
                    { updater.startCheck() }
                }
            }
        )
        val notes = when (s) {
            is UpdateState.Available -> s.update.notes
            is UpdateState.Downloading -> s.update.notes
            is UpdateState.Ready -> s.update.notes
            else -> emptyList()
        }
        notes.take(MAX_NOTES).forEach {
            Text(
                it,
                style = Theme.type.caption,
                color = c.textMuted,
                modifier = Modifier.padding(
                    start = LocalRowInset.current + Space.s8,
                    end = LocalRowInset.current,
                    bottom = Space.s1
                )
            )
        }
        if (s != UpdateState.Off && !canInstall) {
            ListRow(
                title = stringResource(R.string.allow_updates),
                subtitle = stringResource(R.string.allow_updates_hint),
                icon = R.drawable.ic_settings,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
                    )
                }
            )
        }
    }
}

/** Which builds to take and whether they install by themselves. */
@Composable
fun UpdatesSection() {
    val updater = LocalContainer.current.updater
    val state by updater.state.collectAsState()
    val prefs by LocalContainer.current.settings.updates.collectAsState(initial = UpdateSettings())
    val scope = rememberCoroutineScope()
    val channel = UpdateChannel.of(prefs.channel) ?: UpdateChannel.of(BuildConfig.UPDATE_CHANNEL)
    if (state == UpdateState.Off) return

    SectionTitle(stringResource(R.string.updates))
    Group {
        ToggleRow(
            title = stringResource(R.string.experimental_builds),
            hint = stringResource(R.string.experimental_builds_hint),
            checked = channel == UpdateChannel.Experimental,
            icon = R.drawable.ic_sparkles
        ) { on ->
            scope.launch { updater.setChannel(if (on) UpdateChannel.Experimental else UpdateChannel.Stable) }
        }
        ToggleRow(
            title = stringResource(R.string.update_auto_install),
            hint = stringResource(R.string.update_auto_install_hint),
            checked = prefs.autoInstall,
            icon = R.drawable.ic_download
        ) { on -> updater.setAutoInstall(on) }
    }
}

private const val MAX_NOTES = 5
