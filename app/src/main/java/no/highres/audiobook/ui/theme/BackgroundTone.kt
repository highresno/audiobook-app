package no.highres.audiobook.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import no.highres.audiobook.settings.PlaybackPrefs

/**
 * Background tone: Settings' 0–10 slider that makes the background and surfaces a little darker or lighter, with 5
 * as the kit's own colours. 0 is always darkest and 10 lightest, in light and dark alike. Steps are small on
 * purpose: the ends never reach pure black or white. Light and dark each keep their own step.
 */
object BackgroundTone {
    val RANGE = PlaybackPrefs.TONE
    const val DEFAULT = PlaybackPrefs.TONE_DEFAULT

    /** How far one step moves each colour channel, out of 255. */
    private const val LIGHT_STEP = 4
    private const val DARK_STEP = 3

    /** Shifted colours stop here, so the ends stay off pure black and pure white. */
    private const val FLOOR = 4
    private const val CEILING = 251

    /** Channel units (out of 255) a step moves colours: negative is darker. 0 at the default. */
    fun shift(step: Int, dark: Boolean): Int = (step.coerceIn(RANGE) - DEFAULT) * if (dark) DARK_STEP else LIGHT_STEP

    /**
     * [argb] with each channel moved by [shift]. A moved channel stops at the floor or ceiling, unless it was
     * already beyond it (light surfaces that are pure white stay white rather than turn grey).
     */
    fun shiftArgb(argb: Int, shift: Int): Int {
        if (shift == 0) return argb

        fun ch(v: Int): Int {
            val moved = v + shift
            return if (shift > 0) moved.coerceAtMost(maxOf(v, CEILING)) else moved.coerceAtLeast(minOf(v, FLOOR))
        }
        val a = argb ushr 24
        val r = ch(argb shr 16 and 0xFF)
        val g = ch(argb shr 8 and 0xFF)
        val b = ch(argb and 0xFF)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/** [this] moved by [shift] channel units (see [BackgroundTone.shift]). */
fun Color.toned(shift: Int): Color = if (shift == 0) this else Color(BackgroundTone.shiftArgb(toArgb(), shift))

/**
 * The tokens with background, surfaces and borders moved [step] (0–10) darker or lighter. Muted text and control
 * outlines move along only when that pulls them away from the background, so they never lose contrast; body text
 * and accents stay as they are.
 */
fun ColorTokens.withTone(step: Int): ColorTokens {
    val shift = BackgroundTone.shift(step, isDark)
    if (shift == 0) return this
    // Muted text sits on the far side from the background: darker in light, lighter in dark.
    val textShift = if (isDark == (shift > 0)) shift else 0
    return copy(
        bg = bg.toned(shift),
        surface = surface.toned(shift),
        surfaceRaised = surfaceRaised.toned(shift),
        surfaceOverlay = surfaceOverlay.toned(shift),
        border = border.toned(shift),
        borderControl = borderControl.toned(textShift),
        textMuted = textMuted.toned(textShift),
        toneShift = shift
    )
}
