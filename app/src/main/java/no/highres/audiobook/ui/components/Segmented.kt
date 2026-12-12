package no.highres.audiobook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/** A row of equal segments where exactly one is chosen, like the kit's rf-segmented. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val outer = RoundedCornerShape(Radius.md)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = TouchTarget)
            // Grows with large text, and the segments still fill its height.
            .height(IntrinsicSize.Min)
            .clip(outer)
            .border(1.dp, c.border, outer)
            .padding(3.dp)
            // TalkBack reads a value picker ("selected, 2 of 3"), not navigation tabs.
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(if (on) c.borderControl.copy(alpha = 0.3f) else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(i) })
                    .padding(horizontal = Space.s2),
                contentAlignment = Alignment.Center
            ) {
                Text(label, style = Theme.type.bodyStrong, color = if (on) c.text else c.textMuted, maxLines = 1)
            }
        }
    }
}

/**
 * Index of the choice closest to [value], so a value that isn't one of the segments (restored from a backup, say)
 * still shows a sensible selection instead of the first one.
 */
fun nearestChoice(choices: List<Int>, value: Int): Int =
    choices.indices.minByOrNull { kotlin.math.abs(choices[it] - value) } ?: 0
