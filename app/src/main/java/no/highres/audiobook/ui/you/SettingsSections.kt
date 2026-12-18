package no.highres.audiobook.ui.you

import android.app.Activity
import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.player.NightSleep
import no.highres.audiobook.podcast.PlayedDownloads
import no.highres.audiobook.settings.AppSettings
import no.highres.audiobook.settings.DEFAULT_REMOVE_PLAYED_DAYS
import no.highres.audiobook.settings.PlaybackPrefs
import no.highres.audiobook.settings.ThemeMode
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.Group
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.LocalRowInset
import no.highres.audiobook.ui.components.Segmented
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.SliderLook
import no.highres.audiobook.ui.components.SmallButton
import no.highres.audiobook.ui.components.ThinSlider
import no.highres.audiobook.ui.components.ToggleRow
import no.highres.audiobook.ui.components.nearestChoice
import no.highres.audiobook.ui.format.fileSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

private val SKIP_BACK_CHOICES = PlaybackPrefs.SKIP_BACK_CHOICES
private val SKIP_FORWARD_CHOICES = PlaybackPrefs.SKIP_FORWARD_CHOICES

/** Settings' Playback group: skip intervals, smart rewind, mixing with other apps and the night sleep timer. */
@Composable
fun PlaybackSection() {
    val container = LocalContainer.current
    val prefs by container.playbackPrefs.collectAsState()
    val scope = container.appScope
    SectionTitle(stringResource(R.string.playback))
    Group {
        PlaybackRows(prefs, container.settings, scope)
    }
}

@Composable
private fun PlaybackRows(prefs: PlaybackPrefs, settings: AppSettings, scope: CoroutineScope) {
    SegmentedRow(
        R.drawable.ic_rewind_backward_15,
        stringResource(R.string.skip_back_setting),
        SKIP_BACK_CHOICES,
        prefs.skipBackSec
    ) {
        scope.launch { settings.setSkipBack(it) }
    }
    SegmentedRow(
        R.drawable.ic_rewind_forward_30,
        stringResource(R.string.skip_forward_setting),
        SKIP_FORWARD_CHOICES,
        prefs.skipForwardSec
    ) { scope.launch { settings.setSkipForward(it) } }
    ToggleRow(
        stringResource(R.string.smart_rewind),
        stringResource(R.string.smart_rewind_hint),
        prefs.smartRewind,
        icon = R.drawable.ic_arrow_back_up
    ) { on -> scope.launch { settings.setSmartRewind(on) } }
    ToggleRow(
        stringResource(R.string.mix_with_others),
        stringResource(R.string.mix_with_others_hint),
        prefs.mixWithOthers,
        icon = R.drawable.ic_volume
    ) { on -> scope.launch { settings.setMixWithOthers(on) } }
    NightSleepRows(prefs, settings, scope)
    AmbienceRows(prefs, settings, scope)
}

/** Automatic ambience, and the space downloaded ambience music takes, with a way to remove it (ADR 0008). */
@Composable
private fun AmbienceRows(prefs: PlaybackPrefs, settings: AppSettings, scope: CoroutineScope) {
    val library = LocalContainer.current.ambienceLibrary
    ToggleRow(
        stringResource(R.string.automatic_ambience),
        stringResource(R.string.automatic_ambience_hint),
        prefs.automaticAmbience,
        icon = R.drawable.ic_wave_sine
    ) { on -> scope.launch { settings.setAutomaticAmbience(on) } }
    val bytes by library.bytes.collectAsState()
    if (bytes <= 0L) return
    ListRow(
        stringResource(R.string.downloaded_ambience),
        subtitle = "${fileSize(bytes)} · ${stringResource(R.string.downloaded_ambience_hint)}",
        icon = R.drawable.ic_download
    ) {
        SmallButton(stringResource(R.string.remove), onClick = { scope.launch { library.removeAll() } })
    }
}

/** "Sleep timer at night", and when it is on, the hours the night runs between. */
@Composable
private fun NightSleepRows(prefs: PlaybackPrefs, settings: AppSettings, scope: CoroutineScope) {
    ToggleRow(
        stringResource(R.string.night_sleep),
        stringResource(
            R.string.night_sleep_hint,
            stringResource(R.string.hour_clock, prefs.nightStartHour),
            stringResource(R.string.hour_clock, prefs.nightEndHour)
        ),
        prefs.nightSleep,
        icon = R.drawable.ic_moon
    ) { on -> scope.launch { settings.setNightSleep(on) } }
    if (!prefs.nightSleep) return
    HourRow(stringResource(R.string.night_sleep_from), NightSleep.START_HOURS, prefs.nightStartHour) { h ->
        scope.launch { settings.setNightHours(h, prefs.nightEndHour) }
    }
    HourRow(stringResource(R.string.night_sleep_until), NightSleep.END_HOURS, prefs.nightEndHour) { h ->
        scope.launch { settings.setNightHours(prefs.nightStartHour, h) }
    }
}

@Composable
private fun HourRow(label: String, hours: List<Int>, value: Int, onChoose: (Int) -> Unit) {
    ChoiceRow(null, label, SEGMENTED_WIDE) { width ->
        Segmented(
            hours.map { stringResource(R.string.hour_clock, it) },
            hours.indexOf(value).coerceAtLeast(0),
            { i -> onChoose(hours[i]) },
            width
        )
    }
}

/** Settings' Podcasts group: when played episodes' downloads leave the phone. */
@Composable
fun PodcastsSection() {
    val container = LocalContainer.current
    val days by container.settings.removePlayedAfterDays.collectAsState(initial = DEFAULT_REMOVE_PLAYED_DAYS)
    val choices = PlayedDownloads.CHOICES_DAYS
    val labels = choices.map { d ->
        if (d == 0) stringResource(R.string.keep_downloads) else pluralStringResource(R.plurals.after_days, d, d)
    }
    SectionTitle(stringResource(R.string.tab_podcasts))
    Group {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LocalRowInset.current, vertical = Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s2)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s3)
            ) {
                Icon(
                    painterResource(R.drawable.ic_trash),
                    null,
                    tint = Theme.colors.textMuted,
                    modifier = Modifier.size(IconSize.md)
                )
                Text(
                    stringResource(R.string.remove_played_downloads),
                    style = Theme.type.body,
                    color = Theme.colors.text,
                    modifier = Modifier.weight(1f)
                )
            }
            Segmented(labels, nearestChoice(choices, days), { i ->
                container.appScope.launch { container.settings.setRemovePlayedAfterDays(choices[i]) }
            }, Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.remove_played_downloads_hint),
                style = Theme.type.caption,
                color = Theme.colors.textMuted
            )
        }
    }
}

/**
 * Settings' Appearance group: System, Light or Dark, the background tone of the theme in use, and how many covers
 * sit side by side.
 */
@Composable
fun AppearanceSection() {
    val container = LocalContainer.current
    val prefs by container.playbackPrefs.collectAsState()
    val modes = ThemeMode.entries
    val labels = listOf(
        stringResource(R.string.theme_system),
        stringResource(R.string.theme_light),
        stringResource(R.string.theme_dark)
    )
    SectionTitle(stringResource(R.string.appearance))
    Group {
        ChoiceRow(null, stringResource(R.string.theme), SEGMENTED_WIDE) { width ->
            Segmented(labels, modes.indexOf(prefs.theme), { i ->
                container.appScope.launch { container.settings.setTheme(modes[i]) }
            }, width)
        }
        // One slider for the theme on screen; light and dark keep their own step.
        val dark = Theme.colors.isDark
        StepSlider(
            stringResource(R.string.background_tone),
            if (dark) prefs.toneDark else prefs.toneLight,
            PlaybackPrefs.TONE,
            { it.toString() }
        ) { n ->
            container.appScope.launch { container.settings.setBackgroundTone(dark, n) }
        }
        PerRowSlider(stringResource(R.string.books_per_row), prefs.booksPerRow) { n ->
            container.appScope.launch { container.settings.setBooksPerRow(n) }
        }
        PerRowSlider(stringResource(R.string.podcasts_per_row), prefs.podcastsPerRow) { n ->
            container.appScope.launch { container.settings.setPodcastsPerRow(n) }
        }
    }
}

/** How many covers sit side by side, 1 (a list) to 4, with the number shown beside the label. */
@Composable
private fun PerRowSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    val list = stringResource(R.string.per_row_list)
    StepSlider(label, value, PlaybackPrefs.PER_ROW, { if (it == 1) list else it.toString() }, onChange)
}

/** A slider that snaps to whole steps in [range], with the step's [shownLabel] beside the label. */
@Composable
private fun StepSlider(
    label: String,
    value: Int,
    range: IntRange,
    shownLabel: (Int) -> String,
    onChange: (Int) -> Unit
) {
    // Keyed on the stored value, so a restore from Drive shows here too.
    var shown by remember(value) { mutableIntStateOf(value) }
    val shownText = shownLabel(shown)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = LocalRowInset.current)
            .padding(top = Space.s3)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = Theme.type.body, color = Theme.colors.text, modifier = Modifier.weight(1f))
            Text(shownText, style = Theme.type.body, color = Theme.colors.textMuted)
        }
        ThinSlider(
            value = shown.toFloat(),
            onValueChange = { v ->
                val n = v.roundToInt().coerceIn(range)
                if (n != shown) {
                    shown = n
                    onChange(n)
                }
            },
            look = SliderLook.CONTROL,
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = range.last - range.first - 1,
            modifier = Modifier.semantics { stateDescription = shownText }
        )
    }
}

/**
 * Settings' Devices group ("Resume when connected"): chosen cars and earbuds, each with a switch, and Add device.
 * Android 13 and later.
 */
@Composable
fun ResumeSection() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    ResumeDevices()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ResumeDevices() {
    val container = LocalContainer.current
    val autoResume = container.autoResume ?: return
    val devices by container.settings.resumeDevices.collectAsState(initial = emptyList())
    var failed by remember { mutableStateOf(false) }
    val fallbackName = stringResource(R.string.bluetooth_device)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val info = result.data?.getParcelableExtra(
            CompanionDeviceManager.EXTRA_ASSOCIATION,
            AssociationInfo::class.java
        )
        if (info != null) container.appScope.launch { autoResume.added(info, fallbackName) }
    }
    var removing by remember { mutableStateOf(false) }
    SectionTitle(stringResource(R.string.devices))
    Group {
        devices.forEach { d ->
            ToggleRow(
                d.name,
                if (d.enabled) stringResource(R.string.resume_device_hint) else null,
                d.enabled,
                icon = R.drawable.ic_bluetooth
            ) { on -> container.appScope.launch { autoResume.setEnabled(d, on) } }
        }
        ListRow(
            title = stringResource(R.string.add_device),
            subtitle = if (devices.isEmpty()) stringResource(R.string.add_device_hint) else null,
            icon = R.drawable.ic_plus,
            titleColor = Theme.colors.accent,
            onClick = {
                failed = false
                autoResume.pick(
                    onPending = { sender -> picker.launch(IntentSenderRequest.Builder(sender).build()) },
                    onAdded = { info -> container.appScope.launch { autoResume.added(info, fallbackName) } },
                    onFailed = { failed = true }
                )
            }
        )
        if (devices.isNotEmpty()) {
            ListRow(
                title = stringResource(R.string.remove_device),
                icon = R.drawable.ic_trash,
                titleColor = Theme.colors.textMuted,
                onClick = { removing = true }
            )
        }
    }
    if (failed) {
        Text(
            stringResource(R.string.add_device_failed),
            style = Theme.type.caption,
            color = Theme.colors.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
    }
    if (removing) {
        // Removing is one tap per device: the device itself is untouched, and adding it again takes a moment.
        Sheet(onDismiss = { removing = false }, title = stringResource(R.string.remove_device)) {
            devices.forEach { d ->
                ListRow(
                    title = d.name,
                    icon = R.drawable.ic_bluetooth,
                    onClick = {
                        container.appScope.launch { autoResume.remove(d) }
                        if (devices.size <= 1) removing = false
                    }
                ) {
                    Text(stringResource(R.string.remove), style = Theme.type.bodyStrong, color = Theme.colors.danger)
                }
            }
        }
    }
}

/** A setting row with an icon, a label and a few choices on the right. */
@Composable
private fun SegmentedRow(
    @DrawableRes icon: Int,
    label: String,
    choices: List<Int>,
    value: Int,
    onChoose: (Int) -> Unit
) {
    ChoiceRow(icon, label, SEGMENTED_NARROW) { width ->
        Segmented(
            choices.map { stringResource(R.string.seconds_short, it) },
            nearestChoice(choices, value),
            { i -> onChoose(choices[i]) },
            width
        )
    }
}

/**
 * A label with choices on the right. The choices grow to fit their longest label, and with large text they move
 * under the label at full width, so no segment is ever cut off.
 */
@Composable
private fun ChoiceRow(
    @DrawableRes icon: Int?,
    label: String,
    width: Dp,
    choices: @Composable (Modifier) -> Unit
) {
    val c = Theme.colors
    val stacked = LocalDensity.current.fontScale >= STACK_AT_FONT_SCALE
    val heading = @Composable { modifier: Modifier ->
        Row(
            modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s3)
        ) {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = c.textMuted, modifier = Modifier.size(IconSize.md))
            }
            Text(label, style = Theme.type.body, color = c.text, modifier = Modifier.weight(1f))
        }
    }
    if (stacked) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LocalRowInset.current, vertical = Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s2)
        ) {
            heading(Modifier.fillMaxWidth())
            choices(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = TouchTarget)
                .padding(horizontal = LocalRowInset.current, vertical = Space.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s3)
        ) {
            heading(Modifier.weight(1f))
            choices(Modifier.widthIn(min = width).width(IntrinsicSize.Max))
        }
    }
}

private const val STACK_AT_FONT_SCALE = 1.3f
private val SEGMENTED_NARROW = 168.dp
private val SEGMENTED_WIDE = 216.dp
