package no.highres.audiobook.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/** Neutral primary button (text-coloured fill), as in the prototype. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true
) {
    val c = Theme.colors
    Row(
        modifier
            .heightIn(min = TouchTarget + Space.s1)
            .clip(RoundedCornerShape(Radius.md))
            .background(if (enabled) c.text else c.border)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally)
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = c.bg, modifier = Modifier.size(IconSize.md))
        Text(text, style = Theme.type.bodyStrong, color = if (enabled) c.bg else c.textMuted)
    }
}

/** Outlined secondary button. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Theme.colors
    Box(
        modifier
            .heightIn(min = TouchTarget + Space.s1)
            .clip(RoundedCornerShape(Radius.md))
            .border(1.dp, c.borderControl, RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s5),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = Theme.type.bodyStrong, color = c.text)
    }
}

/** Compact pill button for inline actions in rows (Follow). [primary] fills it. */
@Composable
fun SmallButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false) {
    val c = Theme.colors
    val shape = RoundedCornerShape(Radius.full)
    val interaction = remember { MutableInteractionSource() }
    // The whole 48 dp height takes the tap; the pill inside stays compact and shows the ripple.
    Box(
        modifier
            .heightIn(min = TouchTarget)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val gap = Space.s1 + Space.s1 / 2
        Box(
            Modifier
                .padding(vertical = gap)
                .heightIn(min = TouchTarget - gap * 2)
                .clip(shape)
                .then(if (primary) Modifier.background(c.text) else Modifier.border(1.dp, c.borderControl, shape))
                .indication(interaction, ripple())
                .padding(horizontal = Space.s4),
            contentAlignment = Alignment.Center
        ) {
            Text(text, style = Theme.type.label, color = if (primary) c.bg else c.text)
        }
    }
}

/** Icon-only button with a 48 dp target. [label] is read by TalkBack. */
@Composable
fun IconAction(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    tint: Color = Theme.colors.text
) {
    Box(
        modifier
            .size(TouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size))
    }
}

/** Round outline button with text inside, used for -15 / +30 in the player. */
@Composable
fun RoundTextButton(text: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 60.dp) {
    val c = Theme.colors
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .border(1.5.dp, c.borderControl, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = Theme.type.bodyStrong, color = c.text)
    }
}

/** Filled round play/pause button. While [buffering] lasts a moment, a thin ring turns around it. */
@Composable
fun PlayButton(
    playing: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    buffering: Boolean = false
) {
    val c = Theme.colors
    val showRing = rememberSlowBuffering(buffering)
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                // Smaller play buttons (episode rows) still keep a 48 dp place to tap.
                .minimumInteractiveComponentSize()
                .size(size)
                .clip(CircleShape)
                .background(c.text)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(
                    if (playing) {
                        R.drawable.ic_player_pause_filled
                    } else {
                        R.drawable.ic_player_play_filled
                    }
                ),
                null,
                tint = c.bg,
                modifier = Modifier.size(size * 0.38f)
            )
        }
        if (showRing) {
            CircularProgressIndicator(
                modifier = Modifier.size(size + Space.s2),
                color = c.accent,
                strokeWidth = 2.dp,
                trackColor = Color.Transparent
            )
        }
    }
}

/** A short accent text action (Retry, See all, Search, Cancel) with a full 48 dp touch target. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Theme.colors
    Box(
        modifier
            .heightIn(min = TouchTarget)
            .clip(RoundedCornerShape(Radius.sm))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s2),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = Theme.type.bodyStrong, color = if (enabled) c.accent else c.textMuted)
    }
}
