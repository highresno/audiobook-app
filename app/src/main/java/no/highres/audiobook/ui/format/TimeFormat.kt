package no.highres.audiobook.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import no.highres.audiobook.R

/** Clock style: 4:05, 1:02:03. */
fun clock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Short duration: 4h 12m, 35m, 0m. */
fun hoursMinutes(ms: Long): String {
    val totalMin = ms.coerceAtLeast(0) / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

/** The number in a speed label: 1, 1.25, 0.8. */
fun speedNumber(speed: Float): String {
    val rounded = Math.round(speed * 100) / 100f
    return if (rounded == rounded.toInt().toFloat()) rounded.toInt().toString() else rounded.toString()
}

/** Speed label: 1×, 1.25×, 0.8×. */
@Composable
fun speedLabel(speed: Float): String = stringResource(R.string.speed_value, speedNumber(speed))
