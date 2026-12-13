package no.highres.audiobook.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/** Round outlined icon with a small label below, for the quiet action row on book and podcast pages. */
@Composable
fun RoundAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    val c = Theme.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(Space.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s1)
    ) {
        Box(
            Modifier
                .size(TouchTarget)
                .border(LineWidth.hairline, c.border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(icon), null, tint = c.text, modifier = Modifier.size(IconSize.md))
        }
        Text(label, style = Theme.type.caption, color = c.textMuted)
    }
}
