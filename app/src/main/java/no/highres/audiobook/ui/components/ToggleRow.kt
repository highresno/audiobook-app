package no.highres.audiobook.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import no.highres.audiobook.ui.theme.Theme

/** A [ListRow] with a switch. The whole row toggles. */
@Composable
fun ToggleRow(
    title: String,
    hint: String?,
    checked: Boolean,
    @DrawableRes icon: Int? = null,
    onChange: (Boolean) -> Unit
) {
    val c = Theme.colors
    ListRow(title = title, subtitle = hint, icon = icon, onClick = { onChange(!checked) }, toggled = checked) {
        // The row does the toggling, so TalkBack meets one switch instead of a row and a switch.
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = c.accent,
                // A dark thumb on the light dark-mode accent (white on it is only about 2:1); near-white in light mode.
                checkedThumbColor = if (c.isDark) c.bg else c.surfaceRaised,
                uncheckedTrackColor = c.surface,
                uncheckedBorderColor = c.borderControl,
                uncheckedThumbColor = c.borderControl
            )
        )
    }
}
