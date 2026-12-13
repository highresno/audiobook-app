package no.highres.audiobook.resume

/** When a chosen car or earbuds connecting should start the last book or episode. Pure, so it is tested. */
object ResumeRules {
    /** A device that connects again within this resumes only once (Bluetooth often reconnects quickly). */
    const val DEBOUNCE_MS = 60_000L

    /**
     * Resume when the device is chosen and switched on, nothing plays already, there is something to resume, and
     * this device didn't just trigger a resume. A finished book or played episode is never resumed: getting in
     * the car should not start it over and undo "finished".
     */
    fun shouldResume(
        deviceEnabled: Boolean,
        alreadyPlaying: Boolean,
        hasLastItem: Boolean,
        lastResumeAtMs: Long?,
        nowMs: Long,
        lastItemFinished: Boolean = false
    ): Boolean = deviceEnabled &&
        !alreadyPlaying &&
        hasLastItem &&
        !lastItemFinished &&
        (lastResumeAtMs == null || nowMs - lastResumeAtMs >= DEBOUNCE_MS)

    /**
     * Whether the chosen device is now an audio output, from the Bluetooth outputs' addresses. Android may hide
     * most of an address ("XX:XX:XX:XX:AB:CD"), so the last two parts are enough then. When no output gives an
     * address at all, any Bluetooth output counts, as before.
     */
    fun isChosenOutput(outputAddresses: List<String>, deviceAddress: String): Boolean {
        if (outputAddresses.isEmpty()) return false
        val known = outputAddresses.map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        val wanted = deviceAddress.trim().uppercase()
        if (known.isEmpty() || wanted.isEmpty()) return true
        return known.any { it == wanted || (it.startsWith(HIDDEN) && it.takeLast(5) == wanted.takeLast(5)) }
    }

    private const val HIDDEN = "XX:"
}
