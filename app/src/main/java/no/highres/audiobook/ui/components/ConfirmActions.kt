package no.highres.audiobook.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/**
 * The foot of a confirm sheet, as the prototype's dialogs: a quiet Cancel and the action as a real button on the
 * right. With [danger] (delete, remove, unsubscribe, disconnect) the action is outlined in the danger colour, so
 * it never looks like Cancel.
 */
@Composable
fun ConfirmActions(confirm: String, onConfirm: () -> Unit, onCancel: () -> Unit, danger: Boolean = true) {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PillButton(stringResource(R.string.cancel), c.text, Color.Transparent, onCancel)
        PillButton(
            confirm,
            if (danger) c.danger else c.text,
            if (danger) c.danger.copy(alpha = EDGE_ALPHA) else c.borderControl,
            onConfirm
        )
    }
}

@Composable
private fun PillButton(text: String, color: Color, edge: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.full)
    Box(
        Modifier
            .heightIn(min = TouchTarget)
            .clip(shape)
            .border(LineWidth.hairline, edge, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s5),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = Theme.type.bodyStrong, color = color)
    }
}

/** The prototype's danger edge: the danger colour at 45 %. */
private const val EDGE_ALPHA = 0.45f
