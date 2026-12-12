package no.highres.audiobook.resume

/** When a chosen car or earbuds connecting should start the last book or episode. Pure, so it is tested. */
object ResumeRules {
    /** A device that connects again within this resumes only once (Bluetooth often reconnects quickly). */
    const val DEBOUNCE_MS = 60_000L

    /**
     * Resume when the device is chosen and switched on, nothing plays already, there is something to resume, and
     * this device didn't just trigger a resume.
     */
    fun shouldResume(
        deviceEnabled: Boolean,
        alreadyPlaying: Boolean,
        hasLastItem: Boolean,
        lastResumeAtMs: Long?,
        nowMs: Long
    ): Boolean = deviceEnabled &&
        !alreadyPlaying &&
        hasLastItem &&
        (lastResumeAtMs == null || nowMs - lastResumeAtMs >= DEBOUNCE_MS)
}
