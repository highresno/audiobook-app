package no.highres.audiobook.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.player.NightSleep
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ChoiceRow
import no.highres.audiobook.ui.components.SEGMENTED_WIDE
import no.highres.audiobook.ui.components.Segmented
import no.highres.audiobook.ui.components.ToggleRow

/** "Sleep timer at night", and when it is on, the hours the night runs between. */
@Composable
fun NightSleepRows() {
    val container = LocalContainer.current
    val settings = container.settings
    val scope = container.appScope
    val prefs by container.playbackPrefs.collectAsState()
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
