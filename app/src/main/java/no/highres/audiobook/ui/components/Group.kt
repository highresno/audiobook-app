package no.highres.audiobook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** How far rows sit from the edge: the screen's margin, or the card's own inset inside a [Group]. */
val LocalRowInset = staticCompositionLocalOf<Dp> { Space.s5 }

/**
 * A rounded card that holds a few related rows, like a settings group: the prototype's `.group`. Rows inside move
 * in to the card's inset, so their icons line up with the group's label above.
 */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Theme.colors
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Space.s4)
            .clip(shape)
            .background(c.surface)
            .border(LineWidth.hairline, c.border, shape)
    ) {
        CompositionLocalProvider(LocalRowInset provides Space.s4) { content() }
    }
}
