package no.highres.audiobook.player

/** Global playback preferences. Becomes editable on the You tab later. */
data class PlaybackSettings(val skipBackMs: Long = 15_000L, val skipForwardMs: Long = 30_000L)
