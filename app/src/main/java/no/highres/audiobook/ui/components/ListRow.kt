package no.highres.audiobook.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/** One tappable row: optional icon, title, optional subtitle, optional trailing content. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    highlighted: Boolean = false,
    titleColor: Color = Color.Unspecified,
    horizontalPadding: Dp = LocalRowInset.current,
    onClick: (() -> Unit)? = null,
    /** Set for a row that switches something on or off: TalkBack then reads the whole row as one switch. */
    toggled: Boolean? = null,
    /** Shown before the title instead of [icon], such as a small picture. */
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val c = Theme.colors
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTarget + Space.s2)
            .then(
                when {
                    onClick == null -> Modifier
                    toggled != null -> Modifier.toggleable(toggled, role = Role.Switch, onValueChange = { onClick() })
                    else -> Modifier.clickable(onClick = onClick)
                }
            )
            // The current chapter or choice is shown in colour; TalkBack hears "selected".
            .then(if (highlighted) Modifier.semantics { selected = true } else Modifier)
            .padding(horizontal = horizontalPadding, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        if (leading != null) {
            leading()
        } else if (icon != null) {
            Icon(
                painterResource(icon),
                null,
                tint = if (highlighted) c.accent else c.textMuted,
                modifier = Modifier.size(IconSize.md)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = Theme.type.body,
                color = when {
                    titleColor != Color.Unspecified -> titleColor
                    highlighted -> c.accent
                    else -> c.text
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = Theme.type.caption,
                    color = c.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing()
    }
}
