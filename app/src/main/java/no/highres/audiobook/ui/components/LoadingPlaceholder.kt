package no.highres.audiobook.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * A quiet stand-in for a list that is still loading: a few cover-shaped blocks in the surface colour. It only
 * appears after a short wait, so a list that loads at once (nearly always) never flashes it.
 */
@Composable
fun LoadingPlaceholder(modifier: Modifier = Modifier, columns: Int = 2, rows: Int = 2) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SHOW_AFTER_MS)
        show = true
    }
    AnimatedVisibility(show, enter = fadeIn(tween(Motion.STANDARD))) {
        Column(
            modifier
                .fillMaxSize()
                .padding(horizontal = Space.s5, vertical = Space.s10)
                .clearAndSetSemantics { },
            verticalArrangement = Arrangement.spacedBy(Space.s4)
        ) {
            repeat(rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                    repeat(columns) {
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(Theme.colors.surface, RoundedCornerShape(Radius.lg))
                        )
                    }
                }
            }
        }
    }
}

private const val SHOW_AFTER_MS = 200L
