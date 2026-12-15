package no.highres.audiobook.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** Dashed square with a plus. The "add" slot at the end of a cover grid or list. */
@Composable
fun GhostCover(modifier: Modifier = Modifier) {
    val color = Theme.colors.borderControl
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(Radius.md))
            .drawWithContent {
                val r = Radius.md.toPx()
                drawRoundRect(
                    color = color,
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                    )
                )
                drawContent()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_plus),
            contentDescription = null,
            tint = Theme.colors.textMuted,
            modifier = Modifier.size(IconSize.lg)
        )
    }
}

/** Grid tile version: ghost cover with a title and a hint below. */
@Composable
fun GhostTile(title: String, hint: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(Space.s1)
    ) {
        GhostCover(Modifier.fillMaxWidth())
        Text(title, style = Theme.type.bodyStrong, color = Theme.colors.textMuted)
        Text(hint, style = Theme.type.caption, color = Theme.colors.textMuted)
    }
}

/** List version: a small ghost cover with the title and hint beside it, for lists that show one item per row. */
@Composable
fun GhostRow(title: String, hint: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s4)
    ) {
        GhostCover(Modifier.size(CoverSize.list))
        Column(Modifier.weight(1f)) {
            Text(title, style = Theme.type.bodyStrong, color = Theme.colors.textMuted)
            Text(hint, style = Theme.type.caption, color = Theme.colors.textMuted)
        }
    }
}
