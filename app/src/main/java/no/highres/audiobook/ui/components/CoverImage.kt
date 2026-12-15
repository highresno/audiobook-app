package no.highres.audiobook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import java.io.File
import no.highres.audiobook.ui.theme.GeneratedCoverInk
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * Square cover. Shows the image when there is one ([path] is a file path or an https URL), otherwise a calm
 * generated cover with the title.
 */
@Composable
fun CoverImage(
    path: String?,
    title: String,
    modifier: Modifier = Modifier,
    corner: Dp = Radius.md,
    dimmed: Boolean = false,
    outlined: Boolean = true
) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .then(if (outlined) Modifier.border(LineWidth.hairline, Theme.colors.border, shape) else Modifier)
            .alpha(if (dimmed) 0.45f else 1f)
    ) {
        // A deleted file or an image that won't load falls back to the generated cover, never an empty box.
        var failed by remember(path) { mutableStateOf(false) }
        if (path != null && !failed) {
            AsyncImage(
                // Books and custom images are files on the phone; podcast art comes from the web.
                model = if (path.startsWith("http")) path else File(path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            GeneratedCover(title)
        }
    }
}

/** The main colour of the cover made for a book without one, for washes such as the player's glow. */
fun generatedCoverTint(title: String): Color {
    val hue = ((title.hashCode() % 360) + 360) % 360
    return Color.hsv(hue.toFloat(), 0.35f, 0.42f)
}

@Composable
private fun GeneratedCover(title: String) {
    val base = generatedCoverTint(title)
    val dark = lerp(base, GeneratedCoverInk.shade, 0.45f)
    Box(
        Modifier
            .fillMaxSize()
            // The title is read by the tile itself; reading it here too would say it twice.
            .clearAndSetSemantics {}
            .background(Brush.linearGradient(listOf(base, dark))),
        contentAlignment = Alignment.BottomStart
    ) {
        Text(
            title,
            style = Theme.type.titleSm,
            color = GeneratedCoverInk.text,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(Space.s3)
        )
    }
}
