package no.highres.audiobook.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** A short wait before a loading sign shows, so the quick buffering after a seek never flickers one. */
private const val SHOW_AFTER_MS = 600L

/** True once [buffering] has lasted a moment. */
@Composable
fun rememberSlowBuffering(buffering: Boolean): Boolean {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(buffering) {
        if (buffering) {
            delay(SHOW_AFTER_MS)
            slow = true
        } else {
            slow = false
        }
    }
    return slow
}
