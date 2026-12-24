package no.highres.audiobook.ui.format

import android.content.Context
import android.content.res.Configuration
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * File size the way people say it, with Android's own units: 780 MB, 1.1 GB. Written the English way ("1.1", not
 * "1,1"), like every other number in the app, whatever language the phone is set to.
 */
@Composable
fun fileSize(bytes: Long): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val english = remember(context, configuration) { context.inEnglish(configuration) }
    return Formatter.formatShortFileSize(english, bytes)
}

/** The same outside a screen, such as for a toast. */
fun fileSize(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context.inEnglish(context.resources.configuration), bytes)

private fun Context.inEnglish(configuration: Configuration): Context =
    createConfigurationContext(Configuration(configuration).apply { setLocale(Locale.US) })
