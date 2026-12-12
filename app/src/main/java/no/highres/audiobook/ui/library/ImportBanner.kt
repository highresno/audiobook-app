package no.highres.audiobook.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import no.highres.audiobook.ui.components.ProgressLine
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * Quiet bar above the mini player for import progress and short import notes. It never blocks the app,
 * so the listener can keep browsing and playing while a book is copied.
 */
@Composable
fun ImportBanner(text: String, progress: Float? = null, action: String? = null, onAction: () -> Unit = {}) {
    val c = Theme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.s3, vertical = Space.s1)
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surfaceRaised)
            .padding(horizontal = Space.s4, vertical = Space.s3),
        verticalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = Theme.type.small,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (action != null) {
                Text(
                    action,
                    style = Theme.type.bodyStrong,
                    color = c.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.sm))
                        .clickable(role = Role.Button, onClick = onAction)
                        .padding(horizontal = Space.s2, vertical = Space.s1)
                )
            }
        }
        if (progress != null) ProgressLine(progress, active = true)
    }
}
