package no.highres.audiobook.update

/** When an update may restart the app on its own, without the listener asking. */
object UpdateTiming {
    /** A pause shorter than this is a phone call, a stop at the shop, a moment in the car: not a good time. */
    const val QUIET_AFTER_PAUSE_MS = 15 * 60_000L

    /**
     * True when nothing is going on: nothing playing or about to play, no pause in the last
     * [QUIET_AFTER_PAUSE_MS], no car connected, no import, Drive connect or book transfer running.
     */
    fun mayRestart(
        wantsToPlay: Boolean,
        lastActiveWallMs: Long,
        nowWallMs: Long,
        carConnected: Boolean,
        workRunning: Boolean
    ): Boolean = !wantsToPlay &&
        nowWallMs - lastActiveWallMs >= QUIET_AFTER_PAUSE_MS &&
        !carConnected &&
        !workRunning
}
