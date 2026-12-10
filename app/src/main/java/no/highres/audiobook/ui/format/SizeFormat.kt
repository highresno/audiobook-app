package no.highres.audiobook.ui.format

import java.util.Locale

/** File size the way people say it: 780 MB, 1.1 GB. */
fun fileSize(bytes: Long): String {
    val mb = bytes / 1_000_000.0
    return if (mb >= 1000) {
        String.format(Locale.US, "%.1f GB", mb / 1000)
    } else {
        String.format(Locale.US, "%.0f MB", mb.coerceAtLeast(1.0))
    }
}
