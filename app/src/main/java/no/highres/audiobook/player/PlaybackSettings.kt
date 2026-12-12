package no.highres.audiobook.player

import no.highres.audiobook.settings.PlaybackPrefs

/** The playback choices the engine needs, from the You tab. */
data class PlaybackSettings(
    val skipBackMs: Long = 15_000L,
    val skipForwardMs: Long = 30_000L,
    val smartRewind: Boolean = true
) {
    companion object {
        fun from(p: PlaybackPrefs) = PlaybackSettings(p.skipBackSec * 1000L, p.skipForwardSec * 1000L, p.smartRewind)
    }
}
