package no.highres.audiobook.ui.format

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** File size the way people say it, in the phone's own units and language: 780 MB, 1.1 GB. */
@Composable
fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
