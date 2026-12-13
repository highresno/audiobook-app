package no.highres.audiobook.podcast

/** Which downloaded episodes "Remove played downloads" takes off the phone. */
object PlayedDownloads {
    /** The choices offered: keep, after a day, after a week. */
    val CHOICES_DAYS = listOf(0, 1, 7)

    private const val DAY_MS = 24 * 60 * 60 * 1000L

    data class Candidate(
        val id: String,
        val played: Boolean,
        /** When it was last listened to, or null when it was marked played without listening. */
        val lastPlayedAt: Long?,
        /** When the file was written: the time used when it was never listened to. */
        val fileWrittenAt: Long
    )

    /**
     * The ids to remove: played episodes whose last listening (or download) is at least [days] ago. [keepId] is the
     * item in the player, which is never touched. [days] 0 removes nothing.
     */
    fun toRemove(candidates: List<Candidate>, days: Int, nowMs: Long, keepId: String?): List<String> =
        toRemove(candidates, days, nowMs, setOfNotNull(keepId))

    /** [keep]: episodes whose file must stay, such as the one loaded in the player, even if it is played. */
    fun toRemove(candidates: List<Candidate>, days: Int, nowMs: Long, keep: Set<String>): List<String> {
        if (days <= 0) return emptyList()
        val cutoff = nowMs - days * DAY_MS
        return candidates
            .filter { it.played && it.id !in keep && (it.lastPlayedAt ?: it.fileWrittenAt) <= cutoff }
            .map { it.id }
    }
}
