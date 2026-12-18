package no.highres.audiobook.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.player.Ambience
import no.highres.audiobook.player.AmbienceChoice
import no.highres.audiobook.player.AmbienceDownload
import no.highres.audiobook.player.AmbienceKind
import no.highres.audiobook.player.AmbienceRules
import no.highres.audiobook.player.ResolvedAmbience
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.SliderLook
import no.highres.audiobook.ui.components.ThinSlider
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/**
 * The speed sheet's Ambience part (ADR 0008): Off and every ambience as chips, and one volume slider while one is
 * on. A mood Automatic ambience picked carries an "Auto" tag. Music moods show their download here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmbienceSection(
    choice: AmbienceChoice,
    resolved: ResolvedAmbience,
    isEpisode: Boolean,
    onChoice: (AmbienceChoice) -> Unit,
    onPreviewVolume: (Int) -> Unit = {}
) {
    val container = LocalContainer.current
    val c = Theme.colors
    val downloads by container.ambienceLibrary.states.collectAsState()
    var playing by remember(resolved) { mutableStateOf(resolved.ambience) }
    var volume by remember(choice.volume) { mutableIntStateOf(choice.volume) }
    fun pick(a: Ambience?) {
        playing = a
        onChoice(choice.copy(stored = a?.stored ?: AmbienceRules.OFF, volume = volume))
        // Music is fetched as soon as it is chosen, even while paused, so it is ready at Play.
        if (a?.kind == AmbienceKind.MUSIC) container.appScope.launch { container.ambienceLibrary.download(a) }
    }
    Text(
        stringResource(R.string.ambience),
        style = Theme.type.caption,
        color = c.textMuted,
        modifier = Modifier.padding(start = Space.s5, end = Space.s5, top = Space.s4, bottom = Space.s1)
    )
    FlowRow(
        Modifier.padding(horizontal = Space.s5).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
        verticalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        Chip(stringResource(R.string.off), selected = playing == null, onClick = { pick(null) })
        Ambience.choicesFor(isEpisode).forEach { a ->
            val name = stringResource(ambienceName(a))
            val auto = resolved.auto && resolved.ambience == a && playing == a
            Chip(
                label = if (auto) "$name · ${stringResource(R.string.ambience_auto)}" else name,
                selected = playing == a,
                progress = (downloads[a] as? AmbienceDownload.Downloading)?.progress,
                onClick = { pick(a) }
            )
        }
    }
    val chosen = playing
    when {
        chosen != null && downloads[chosen] == AmbienceDownload.Failed -> Text(
            stringResource(R.string.ambience_download_failed),
            style = Theme.type.caption,
            color = c.warning,
            modifier = Modifier
                .padding(horizontal = Space.s5, vertical = Space.s2)
                .selectable(selected = false, role = Role.Button, onClick = { pick(chosen) })
        )

        chosen != null && downloads[chosen] is AmbienceDownload.Downloading -> Text(
            stringResource(R.string.ambience_downloading, stringResource(ambienceName(chosen))),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
    }
    if (chosen != null) {
        val spoken = stringResource(R.string.ambience_volume_value, volume)
        Row(
            Modifier.padding(start = Space.s5, end = Space.s5, top = Space.s3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.ambience_volume), style = Theme.type.body, color = c.text)
        }
        ThinSlider(
            value = volume.toFloat(),
            onValueChange = {
                volume = it.toInt().coerceIn(0, 100)
                onPreviewVolume(volume)
            },
            look = SliderLook.CONTROL,
            // Heard while dragging, saved once when let go. Only the volume: a mood Auto picked stays Auto.
            onValueChangeFinished = { onChoice(choice.copy(volume = volume)) },
            valueRange = 0f..100f,
            modifier = Modifier.padding(horizontal = Space.s5).semantics { stateDescription = spoken }
        )
    }
}

/** One ambience choice: a small outlined pill, filled when chosen, with a ring while its music downloads. */
@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit, progress: Float? = null) {
    val c = Theme.colors
    val shape = RoundedCornerShape(Radius.full)
    Row(
        Modifier
            .heightIn(min = TouchTarget)
            .clip(shape)
            .background(if (selected) c.surfaceRaised else Color.Transparent)
            .border(LineWidth.hairline, if (selected) c.accent else c.borderControl, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = Space.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        if (progress != null) {
            CircularProgressIndicator(
                progress = { progress },
                color = c.accent,
                trackColor = c.borderControl,
                strokeWidth = LineWidth.bold,
                modifier = Modifier.size(Space.s4)
            )
        }
        Text(label, style = Theme.type.bodyStrong, color = if (selected) c.text else c.textMuted, maxLines = 1)
    }
}

@StringRes
fun ambienceName(a: Ambience): Int = when (a) {
    Ambience.RAIN -> R.string.ambience_rain
    Ambience.FIREPLACE -> R.string.ambience_fireplace
    Ambience.WIND -> R.string.ambience_wind
    Ambience.SPACE_HUM -> R.string.ambience_space_hum
    Ambience.SCI_FI -> R.string.ambience_sci_fi
    Ambience.FANTASY -> R.string.ambience_fantasy
    Ambience.DRAMA -> R.string.ambience_drama
    Ambience.THRILLER -> R.string.ambience_thriller
    Ambience.MYSTERY -> R.string.ambience_mystery
    Ambience.CALM -> R.string.ambience_calm
    Ambience.FOREST -> R.string.ambience_forest
}
