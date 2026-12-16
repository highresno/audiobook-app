package no.highres.audiobook.player

/** "Sleep timer at night": pressing play between two hours starts the sleep timer with the last length. */
object NightSleep {
    /** Hours the night can start and end at, as Settings offers them. */
    val START_HOURS = listOf(21, 22, 23, 0)
    val END_HOURS = listOf(5, 6, 7, 8)
    const val DEFAULT_START_HOUR = 22
    const val DEFAULT_END_HOUR = 6

    /** Stored instead of minutes when the last choice was "End of chapter". */
    const val END_OF_CHAPTER = -1

    /** Used when no length was ever chosen in the sleep sheet. */
    const val DEFAULT_MINUTES = 30

    /** What the night timer is set to. */
    sealed interface Choice {
        data class Minutes(val minutes: Int) : Choice

        data object EndOfChapter : Choice
    }

    /** The stored last choice: minutes, [END_OF_CHAPTER], or 0 when none was ever made. */
    fun choice(last: Int): Choice = when {
        last == END_OF_CHAPTER -> Choice.EndOfChapter
        last > 0 -> Choice.Minutes(last)
        else -> Choice.Minutes(DEFAULT_MINUTES)
    }

    /** True from [startHour]:00 up to (not including) [endHour]:00, across midnight when the start is later. */
    fun inWindow(startHour: Int, endHour: Int, hour: Int, minute: Int): Boolean {
        val now = hour * 60 + minute
        val start = startHour * 60
        val end = endHour * 60
        return when {
            start == end -> false
            start < end -> now in start until end
            else -> now >= start || now < end
        }
    }

    /** Whether playing that starts now should start the timer. The car never gets one. */
    fun shouldStart(enabled: Boolean, timerRunning: Boolean, carConnected: Boolean, inWindow: Boolean): Boolean =
        enabled && !timerRunning && !carConnected && inWindow
}
