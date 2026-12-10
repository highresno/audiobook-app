package no.highres.audiobook

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import no.highres.audiobook.player.PlaybackService
import no.highres.audiobook.ui.AppShell
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.theme.AudiobookTheme

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AudiobookApp).container
        setContent {
            CompositionLocalProvider(LocalContainer provides container) {
                AudiobookTheme {
                    AppShell()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Binding a controller keeps the playback service (and its notification) alive while we play.
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controller = MediaController.Builder(this, token).buildAsync()
    }

    override fun onStop() {
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onStop()
    }
}
