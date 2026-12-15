package no.highres.audiobook.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Theme

/**
 * The prototype's two sliders on Material's slider (which keeps dragging, tapping, TalkBack and 48 dp touch):
 * - [SliderLook.SCRUBBER]: the player's position. A 3 dp line, the played part in the accent colour, and a small
 *   round accent thumb with a soft glow that grows while held (prototype `.scrub`).
 * - [SliderLook.CONTROL]: settings such as speed. A 4 dp accent line and a raised round thumb ringed in accent
 *   (prototype `.rf-slider`).
 */
enum class SliderLook { SCRUBBER, CONTROL }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    look: SliderLook,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val c = Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val held = dragged || pressed
    val grow by animateFloatAsState(
        if (held) (if (look == SliderLook.SCRUBBER) SCRUB_GROW else CONTROL_GROW) else 1f,
        tween(Motion.MICRO),
        label = "thumb"
    )
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interaction,
        steps = steps,
        valueRange = valueRange,
        thumb = {
            val thumbColor = if (enabled) c.accent else c.border
            when (look) {
                SliderLook.SCRUBBER -> Box(Modifier.size(THUMB_BOX), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(SCRUB_THUMB).scale(grow)) {
                        if (enabled) {
                            drawCircle(
                                Brush.radialGradient(
                                    listOf(thumbColor.copy(alpha = GLOW_ALPHA), Color.Transparent),
                                    radius = size.minDimension
                                ),
                                radius = size.minDimension
                            )
                        }
                        drawCircle(thumbColor)
                    }
                }

                SliderLook.CONTROL -> Box(Modifier.size(THUMB_BOX), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(CONTROL_THUMB).scale(grow)) {
                        drawCircle(c.surfaceRaised)
                        drawCircle(
                            thumbColor,
                            style = Stroke(width = 2.dp.toPx()),
                            radius =
                                size.minDimension / 2 - 1.dp.toPx()
                        )
                    }
                }
            }
        },
        track = { state ->
            val (played, rest, thickness) = when (look) {
                SliderLook.SCRUBBER -> Triple(
                    if (enabled) c.accent else c.border,
                    c.text.copy(alpha = WASH_ALPHA),
                    SCRUB_TRACK
                )

                SliderLook.CONTROL -> Triple(if (enabled) c.accent else c.border, c.borderControl, CONTROL_TRACK)
            }
            Canvas(Modifier.fillMaxWidth().height(thickness)) { drawTrack(fraction(state), played, rest) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
private fun fraction(state: SliderState): Float {
    val range = state.valueRange
    val span = range.endInclusive - range.start
    return if (span <= 0f) 0f else ((state.value - range.start) / span).coerceIn(0f, 1f)
}

private fun DrawScope.drawTrack(fraction: Float, played: Color, rest: Color) {
    val r = CornerRadius(size.height / 2, size.height / 2)
    drawRoundRect(rest, cornerRadius = r)
    if (fraction > 0f) drawRoundRect(played, Offset.Zero, Size(size.width * fraction, size.height), r)
}

private val THUMB_BOX: Dp = 24.dp
private val SCRUB_THUMB: Dp = 13.dp
private val CONTROL_THUMB: Dp = 20.dp
private val SCRUB_TRACK: Dp = 3.dp
private val CONTROL_TRACK: Dp = 4.dp
private const val SCRUB_GROW = 1.35f
private const val CONTROL_GROW = 1.08f
private const val GLOW_ALPHA = 0.45f

/** The prototype's `--rf-wash-strong` is 7–8 %; a little more, so the line stays visible in sunlight. */
private const val WASH_ALPHA = 0.14f
