package no.highres.audiobook.ui.components

import androidx.annotation.DrawableRes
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/**
 * A label with choices on the right. The choices grow to fit their longest label, and with large text they move
 * under the label at full width, so no segment is ever cut off.
 */
@Composable
fun ChoiceRow(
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

/** How wide the choices are at least: two or three short ones, or longer ones. */
val SEGMENTED_NARROW = 168.dp
val SEGMENTED_WIDE = 216.dp
