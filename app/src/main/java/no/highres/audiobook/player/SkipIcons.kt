package no.highres.audiobook.player

/** Which skip icon the notification, lock screen and car show for a skip of some seconds. Pure, so it is tested. */
enum class SkipIcon { BACK_5, BACK_10, BACK_15, BACK_30, BACK, FORWARD_5, FORWARD_10, FORWARD_15, FORWARD_30, FORWARD }

object SkipIcons {
    /** The icon with the listener's own number on it, or a plain arrow for a length that has no icon. */
    fun back(seconds: Long): SkipIcon = when (seconds) {
        5L -> SkipIcon.BACK_5
        10L -> SkipIcon.BACK_10
        15L -> SkipIcon.BACK_15
        30L -> SkipIcon.BACK_30
        else -> SkipIcon.BACK
    }

    fun forward(seconds: Long): SkipIcon = when (seconds) {
        5L -> SkipIcon.FORWARD_5
        10L -> SkipIcon.FORWARD_10
        15L -> SkipIcon.FORWARD_15
        30L -> SkipIcon.FORWARD_30
        else -> SkipIcon.FORWARD
    }
}
