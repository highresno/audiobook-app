package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayedDownloadsTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day

    private fun c(id: String, played: Boolean = true, lastPlayedAt: Long? = now - 2 * day, written: Long = 0L) =
        PlayedDownloads.Candidate(id, played, lastPlayedAt, written)

    @Test
    fun offRemovesNothing() = assertEquals(emptyList<String>(), PlayedDownloads.toRemove(listOf(c("a")), 0, now, null))

    @Test
    fun onlyPlayedEpisodesPastTheLimitGo() {
        val list = listOf(
            c("old"),
            c("recent", lastPlayedAt = now - day / 2),
            c("unplayed", played = false),
            c("markedOnly", lastPlayedAt = null, written = now - 3 * day),
            c("markedFresh", lastPlayedAt = null, written = now - day / 2)
        )
        assertEquals(listOf("old", "markedOnly"), PlayedDownloads.toRemove(list, 1, now, null))
        assertEquals(emptyList<String>(), PlayedDownloads.toRemove(list, 7, now, null))
    }

    @Test
    fun theItemInThePlayerKeepsItsFile() =
        assertEquals(emptyList<String>(), PlayedDownloads.toRemove(listOf(c("a")), 1, now, keepId = "a"))

    @Test
    fun aPlayedEpisodeStillLoadedInThePlayerKeepsItsFile() {
        val list = listOf(c("loaded"), c("resume"), c("other"))
        assertEquals(
            listOf("other"),
            PlayedDownloads.toRemove(list, 1, now, keep = setOf("loaded", "resume"))
        )
    }
}
