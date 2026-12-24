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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Segment
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

/**
 * A row of equal segments where exactly one is chosen, like the kit's rf-segmented. [spoken] gives TalkBack a
 * fuller label per segment ("15 minutes" for "15") when the short one needs its unit.
 */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    spoken: List<String>? = null
) {
    val c = Theme.colors
    val outer = RoundedCornerShape(Radius.md)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = TouchTarget)
            // Grows with large text, and the segments still fill its height.
            .height(IntrinsicSize.Min)
            .clip(outer)
            .background(c.surface)
            .border(LineWidth.hairline, c.borderControl.copy(alpha = 0.5f), outer)
            .padding(Segment.inset)
            // TalkBack reads a value picker ("selected, 2 of 3"), not navigation tabs.
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Segment.gap)
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val inner = RoundedCornerShape(Radius.sm)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(inner)
                    // The chosen one is a raised, outlined segment (the kit's rf-segmented), clear even in sunlight.
                    .background(if (on) c.surfaceRaised else Color.Transparent)
                    .border(LineWidth.hairline, if (on) c.borderControl else Color.Transparent, inner)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(i) })
                    .then(
                        spoken?.getOrNull(i)?.let { said -> Modifier.semantics { contentDescription = said } }
                            ?: Modifier
                    )
                    .padding(horizontal = Space.s1),
                contentAlignment = Alignment.Center
            ) {
                // With large text a long label gets a little smaller instead of being cut off.
                BasicText(
                    label,
                    style = Theme.type.bodyStrong.copy(color = if (on) c.text else c.textMuted),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = SMALLEST_LABEL,
                        maxFontSize = Theme.type.bodyStrong.fontSize
                    )
                )
            }
        }
    }
}

private val SMALLEST_LABEL = 9.sp

/**
 * Index of the choice closest to [value], so a value that isn't one of the segments (restored from a backup, say)
 * still shows a sensible selection instead of the first one.
 */
fun nearestChoice(choices: List<Int>, value: Int): Int =
    choices.indices.minByOrNull { kotlin.math.abs(choices[it] - value) } ?: 0
