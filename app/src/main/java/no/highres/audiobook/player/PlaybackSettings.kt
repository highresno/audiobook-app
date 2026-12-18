package no.highres.audiobook.player

import no.highres.audiobook.settings.PlaybackPrefs

/** The playback choices the engine needs, from the You tab. */
data class PlaybackSettings(
    val skipBackMs: Long = 15_000L,
    val skipForwardMs: Long = 30_000L,
    val smartRewind: Boolean = true,
    /** Shake the phone for ten more minutes while a sleep timer runs. */
    val shake: Boolean = true,
    /** Lower the volume over the sleep timer's last 10 seconds (SleepTimerLogic.FADE_MS, as SPEC.md says). */
    val fade: Boolean = true,
    /** Start the sleep timer by itself when playing starts at night (Settings, off by default). */
    val nightSleep: Boolean = false,
    val nightStartHour: Int = NightSleep.DEFAULT_START_HOUR,
    val nightEndHour: Int = NightSleep.DEFAULT_END_HOUR,
    /** The last length picked in the sleep sheet: minutes, [NightSleep.END_OF_CHAPTER], or 0 for none yet. */
    val lastSleepChoice: Int = 0,
    /** Books without their own ambience choice get one from their genre. */
    val automaticAmbience: Boolean = false,
    /** Keep playing alongside music or other audio from another app, instead of pausing (no audio focus). */
    val mixWithOthers: Boolean = false
) {
    companion object {
        fun from(p: PlaybackPrefs) = PlaybackSettings(
            p.skipBackSec * 1000L,
            p.skipForwardSec * 1000L,
            p.smartRewind,
            shake = p.shakeToExtend,
            fade = p.fadeOut,
            nightSleep = p.nightSleep,
            nightStartHour = p.nightStartHour,
            nightEndHour = p.nightEndHour,
            lastSleepChoice = p.lastSleepChoice,
            automaticAmbience = p.automaticAmbience,
            mixWithOthers = p.mixWithOthers
        )
    }
}
