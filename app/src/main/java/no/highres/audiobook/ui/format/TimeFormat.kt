package no.highres.audiobook.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale
import no.highres.audiobook.R

/** Clock style: 4:05, 1:02:03. */
fun clock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    // Western digits always, like every other number on the player.
    return if (h > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
    } else {
        String.format(Locale.ROOT, "%d:%02d", m, sec)
    }
}

/**
 * Time left as it will really pass: what remains of the audio at the listening speed. Every "left" in the app
 * uses this, so the player, the Continue card and the book page agree.
 */
fun timeLeftMs(remainingAudioMs: Long, speed: Float): Long =
    (remainingAudioMs.coerceAtLeast(0) / speed.coerceIn(MIN_SPEED, MAX_SPEED)).toLong()

private const val MIN_SPEED = 0.25f
private const val MAX_SPEED = 4f

/** Whole hours and the minutes left over, for [hoursMinutes]. */
fun hoursAndMinutes(ms: Long): Pair<Long, Long> {
    val totalMin = ms.coerceAtLeast(0) / 60_000
    return totalMin / 60 to totalMin % 60
}

/** Short duration: 4h 12m, 35m, 0m. */
@Composable
fun hoursMinutes(ms: Long): String {
    val (h, m) = hoursAndMinutes(ms)
    return if (h > 0) stringResource(R.string.duration_hm, h, m) else stringResource(R.string.duration_m, m)
}

/** The number in a speed label: 1, 1.25, 0.8. */
fun speedNumber(speed: Float): String {
    val rounded = Math.round(speed * 100) / 100f
    return if (rounded == rounded.toInt().toFloat()) rounded.toInt().toString() else rounded.toString()
}

/** Speed label: 1×, 1.25×, 0.8×. */
@Composable
fun speedLabel(speed: Float): String = stringResource(R.string.speed_value, speedNumber(speed))
