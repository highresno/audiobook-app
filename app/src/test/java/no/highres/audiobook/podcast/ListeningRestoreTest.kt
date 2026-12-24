package no.highres.audiobook.podcast

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.drive.SnapshotBookmark
import no.highres.audiobook.drive.SnapshotEpisode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Places, played marks and bookmarks from library.json land on the right episodes, and never over newer ones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ListeningRestoreTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries().build()

    @After
    fun tearDown() = db.close()

    private fun episode(guid: String, url: String = "https://x/$guid.mp3", positionMs: Long = 0) = Episode(
        id = PodcastIds.episodeId("p", guid),
        podcastId = "p",
        guid = guid,
        title = guid,
        publishedAt = 1,
        audioUrl = url,
        positionMs = positionMs,
        isNew = true
    )

    private suspend fun store(vararg episodes: Episode) {
        db.podcasts().insert(Podcast(id = "p", feedUrl = "u", title = "Show"))
        db.podcasts().insertEpisodes(episodes.toList())
    }

    private suspend fun restore(vararg episodes: SnapshotEpisode) = ListeningRestore.apply(
        db,
        "p",
        episodes.toList(),
        db.podcasts().episodeAddresses("p").map { EpisodeMatch.Stored(it.id, it.audioUrl) }
    )

    @Test
    fun anEpisodeGetsItsPlaceAndBookmarksBack() = runBlocking {
        store(episode("one"))
        val saved = SnapshotEpisode(
            guid = "one",
            audioUrl = "https://x/one.mp3",
            positionMs = 90_000,
            playedAt = 7,
            bookmarks = listOf(SnapshotBookmark(10_000, "Nice", 3))
        )
        restore(saved)
        // Twice, as when Drive is connected again: nothing doubles.
        restore(saved)
        val id = PodcastIds.episodeId("p", "one")
        val e = db.podcasts().episode(id)!!
        assertEquals(90_000L, e.positionMs)
        assertEquals(7L, e.lastPlayedAt)
        assertEquals(false, e.isNew)
        assertEquals("Nice", db.episodeBookmarks().observe(id).first().single().note)
    }

    @Test
    fun aPlayedEpisodeIsPlayedAgainAlsoWhenOnlyItsAddressMatches() = runBlocking {
        store(episode("new-guid", url = "https://x/one.mp3"))
        restore(SnapshotEpisode(guid = "old-guid", audioUrl = "https://x/one.mp3", played = true))
        assertTrue(db.podcasts().episode(PodcastIds.episodeId("p", "new-guid"))!!.played)
    }

    @Test
    fun aPlaceAlreadyOnThePhoneIsKept() = runBlocking {
        store(episode("one", positionMs = 5_000))
        restore(SnapshotEpisode(guid = "one", audioUrl = "https://x/one.mp3", positionMs = 90_000))
        assertEquals(5_000L, db.podcasts().episode(PodcastIds.episodeId("p", "one"))!!.positionMs)
    }

    @Test
    fun anEpisodeThatLeftTheFeedIsSkipped() = runBlocking {
        store(episode("one"))
        restore(SnapshotEpisode(guid = "gone", audioUrl = "https://x/gone.mp3", positionMs = 90_000))
        assertEquals(0L, db.podcasts().episode(PodcastIds.episodeId("p", "one"))!!.positionMs)
    }
}
