package no.highres.audiobook.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt
import no.highres.audiobook.settings.PlaybackPrefs

/**
 * Background tone: Settings' 0–10 slider that makes the background and surfaces darker or lighter, with 5 as the
 * kit's own colours. 0 is always darkest and 10 lightest, in light and dark alike. Light and dark each keep their
 * own step.
 *
 * Colours are mixed towards black or white rather than shifted, so surfaces keep their order and never merge.
 * Each theme has little room on one side (light can't get much whiter, dark can't get much blacker), so that side
 * takes bigger steps to show at all.
 */
object BackgroundTone {
    val RANGE = PlaybackPrefs.TONE
    const val DEFAULT = PlaybackPrefs.TONE_DEFAULT

    /** Share mixed in per step away from the theme's own end: light towards black, dark towards white. */
    private const val FAR_PER_STEP = 0.06f

    /** Share mixed in per step towards the theme's own end: light towards white, dark towards black. */
    private const val NEAR_PER_STEP = 0.16f

    /**
     * How much of black (negative) or white (positive) is mixed in at [step], from -1 to 1. 0 at the default.
     */
    fun mix(step: Int, dark: Boolean): Float {
        val steps = step.coerceIn(RANGE) - DEFAULT
        val towardsWhite = steps > 0
        // Light's far side is black, dark's far side is white.
        val far = towardsWhite == dark
        return steps * if (far) FAR_PER_STEP else NEAR_PER_STEP
    }

    /** [argb] with [mix] of black (negative) or white (positive) mixed in. Alpha is kept. */
    fun mixArgb(argb: Int, mix: Float): Int {
        if (mix == 0f) return argb
        val m = mix.coerceIn(-1f, 1f)

        fun ch(v: Int): Int = (if (m > 0) v + (255 - v) * m else v * (1 + m)).roundToInt().coerceIn(0, 255)
        val a = argb ushr 24
        val r = ch(argb shr 16 and 0xFF)
        val g = ch(argb shr 8 and 0xFF)
        val b = ch(argb and 0xFF)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/** [this] with [mix] of black (negative) or white (positive) mixed in (see [BackgroundTone.mix]). */
fun Color.toned(mix: Float): Color = if (mix == 0f) this else Color(BackgroundTone.mixArgb(toArgb(), mix))

/**
 * The tokens with background, surfaces and borders moved [step] (0–10) darker or lighter. Muted text and control
 * outlines move along only when that pulls them away from the background, so they stay readable; body text and
 * accents stay as they are.
 */
fun ColorTokens.withTone(step: Int): ColorTokens {
    val mix = BackgroundTone.mix(step, isDark)
    if (mix == 0f) return this
    // Muted text sits on the far side from the background: darker in light, lighter in dark.
    val textMix = if (isDark == (mix > 0)) mix else 0f
    return copy(
        bg = bg.toned(mix),
        surface = surface.toned(mix),
        surfaceRaised = surfaceRaised.toned(mix),
        surfaceOverlay = surfaceOverlay.toned(mix),
        border = border.toned(mix),
        borderControl = borderControl.toned(textMix),
        textMuted = textMuted.toned(textMix),
        toneMix = mix
    )
}
