package no.highres.audiobook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** "Continue": something half heard, with what is left and a play button. At the top of Library and Podcasts. */
@Composable
fun ContinueRow(
    artwork: String?,
    title: String,
    detail: String,
    fraction: Float,
    onOpen: () -> Unit,
    onPlay: () -> Unit
) {
    val c = Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surface)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s4)
    ) {
        CoverImage(artwork, title, Modifier.size(CoverSize.row))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.library_continue), style = Theme.type.label, color = c.textMuted)
            Text(
                title,
                style = Theme.type.titleSm,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                detail,
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.size(Space.s3))
            ProgressLine(fraction, active = false)
        }
        PlayButton(playing = false, label = stringResource(R.string.play), onClick = onPlay, size = 48.dp)
    }
}
