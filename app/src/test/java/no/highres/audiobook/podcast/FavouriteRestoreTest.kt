package no.highres.audiobook.podcast

import no.highres.audiobook.drive.SnapshotFavourite
import org.junit.Assert.assertEquals
import org.junit.Test

class FavouriteRestoreTest {
    private val podcast = "pod_1"
    private val byGuid = PodcastIds.episodeId(podcast, "g1")

    @Test
    fun findsAFavouriteByItsGuid() {
        val stored = listOf(EpisodeMatch.Stored(byGuid, "https://host.example/new-address.mp3"))
        val found = FavouriteRestore.match(
            podcast,
            listOf(SnapshotFavourite("g1", "https://old.example/a.mp3", 5)),
            stored
        )
        assertEquals(mapOf(byGuid to 5L), found)
    }

    @Test
    fun findsAFavouriteByItsAudioWhenTheGuidChanged() {
        val stored = listOf(EpisodeMatch.Stored("ep_other", "http://cdn.example/a.mp3?track=1"))
        val found = FavouriteRestore.match(
            podcast,
            listOf(SnapshotFavourite("gone", "https://cdn.example/a.mp3", 7)),
            stored
        )
        assertEquals(mapOf("ep_other" to 7L), found)
    }

    @Test
    fun leavesOutFavouritesNoLongerInTheFeed() {
        val stored = listOf(EpisodeMatch.Stored(byGuid, "https://cdn.example/a.mp3"))
        val found = FavouriteRestore.match(
            podcast,
            listOf(SnapshotFavourite("x", "https://cdn.example/b.mp3", 1)),
            stored
        )
        assertEquals(emptyMap<String, Long>(), found)
    }
}
