package no.highres.audiobook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import no.highres.audiobook.ui.theme.Theme

/** Thin progress bar. Accent only when [active] (playing or busy), otherwise quiet text colour. */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, active: Boolean = false, height: Dp = 3.dp) {
    val c = Theme.colors
    Box(
        modifier
            .fillMaxWidth()
            // TalkBack hears how far along it is.
            .progressSemantics(fraction.coerceIn(0f, 1f))
            .height(height)
            .clip(RoundedCornerShape(height))
            .background(c.border)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(if (active) c.accent else c.textMuted)
        )
    }
}
