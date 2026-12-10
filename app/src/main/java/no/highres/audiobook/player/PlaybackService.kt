package no.highres.audiobook.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.future
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.MainActivity

/** Puts the engine's player on the lock screen, in the notification and on Bluetooth buttons. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as AudiobookApp).container
        val engine = container.engine
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, engine.sessionPlayer)
            .setSessionActivity(open)
            .setCallback(
                object : MediaSession.Callback {
                    // A headset or car pressed play while nothing was loaded: continue the last book.
                    override fun onPlaybackResumption(
                        mediaSession: MediaSession,
                        controller: MediaSession.ControllerInfo
                    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = container.appScope.future {
                        engine.prepareForResumption() ?: throw UnsupportedOperationException("Nothing to resume")
                    }
                }
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        // The player belongs to the engine and lives as long as the process.
        session?.release()
        session = null
        super.onDestroy()
    }
}
