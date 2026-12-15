package no.highres.audiobook.ui.player

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Theme

/**
 * The cover's main colour, made readable on the player's background, for the player's accent (the scrubber and
 * active controls). The theme's blue while the cover loads, and for covers that are grey, black or white.
 */
@Composable
fun rememberCoverAccent(artwork: String?): Color {
    val c = Theme.colors
    val context = LocalContext.current
    var picked by remember(artwork, c.isDark) { mutableStateOf<Color?>(null) }
    LaunchedEffect(artwork, c.isDark) {
        picked = artwork?.let { loadPixels(context, it) }
            ?.let { CoverAccent.pick(it, c.isDark) }
            ?.let { Color(it) }
    }
    val target = picked ?: c.accent
    val shown by animateColorAsState(target, tween(Motion.PANEL), label = "accent")
    return shown
}

private suspend fun loadPixels(context: Context, artwork: String): IntArray? = withContext(Dispatchers.IO) {
    try {
        val request = ImageRequest.Builder(context)
            .data(if (artwork.startsWith("http")) artwork else File(artwork))
            .size(SAMPLE_PX)
            .allowHardware(false)
            .build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            ?: return@withContext null
        IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

private const val SAMPLE_PX = 48

/** Picks a cover's accent colour from its pixels. Pure, so it is tested without a phone. */
object CoverAccent {
    private const val BUCKETS = 24
    private const val MIN_SATURATION = 0.25f
    private const val MIN_SHARE = 0.04f

    /**
     * The most present colourful hue, weighted by how colourful each pixel is, as an ARGB int. Lightness is moved
     * so it reads on the background: darker on light backgrounds, lighter on dark ones. Null when the cover has
     * almost no colour.
     */
    fun pick(pixels: IntArray, dark: Boolean): Int? {
        if (pixels.isEmpty()) return null
        val weight = FloatArray(BUCKETS)
        val satSum = FloatArray(BUCKETS)
        val hueX = FloatArray(BUCKETS)
        val hueY = FloatArray(BUCKETS)
        var counted = 0
        for (p in pixels) {
            if ((p ushr 24) < 128) continue
            counted++
            val hsl = toHsl(p)
            val s = hsl[1]
            val l = hsl[2]
            if (s < MIN_SATURATION || l < 0.12f || l > 0.92f) continue
            val b = ((hsl[0] / 360f) * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
            val w = s * (1f - kotlin.math.abs(l - 0.5f))
            weight[b] += w
            satSum[b] += s * w
            val rad = Math.toRadians(hsl[0].toDouble())
            hueX[b] += (kotlin.math.cos(rad) * w).toFloat()
            hueY[b] += (kotlin.math.sin(rad) * w).toFloat()
        }
        if (counted == 0) return null
        val best = weight.indices.maxBy { weight[it] }
        if (weight[best] < counted * MIN_SHARE) return null
        val hue = ((Math.toDegrees(kotlin.math.atan2(hueY[best], hueX[best]).toDouble()) + 360) % 360).toFloat()
        val sat = (satSum[best] / weight[best]).coerceIn(0.45f, 0.85f)
        val light = if (dark) 0.68f else 0.42f
        return fromHsl(hue, sat, light)
    }

    private fun toHsl(argb: Int): FloatArray {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        val d = max - min
        if (d == 0f) return floatArrayOf(0f, 0f, l)
        val s = d / (1f - kotlin.math.abs(2f * l - 1f))
        val h = when (max) {
            r -> 60f * (((g - b) / d) % 6f)
            g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
    }

    private fun fromHsl(h: Float, s: Float, l: Float): Int {
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r, g, b) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        fun ch(v: Float) = ((v + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
