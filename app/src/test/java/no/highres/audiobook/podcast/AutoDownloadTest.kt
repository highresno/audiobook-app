package no.highres.audiobook.podcast

import no.highres.audiobook.data.DownloadState
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoDownloadTest {
    private fun ep(id: String, day: Long, played: Boolean = false, download: DownloadState = DownloadState.NONE) =
        AutoDownload.Candidate(id, played, day * 86_400_000L, download)

    @Test
    fun theNewestThreeUnplayedAreDownloaded() {
        val eps = listOf(ep("a", 1), ep("b", 2), ep("c", 3), ep("d", 4), ep("e", 5))
        assertEquals(listOf("e", "d", "c"), AutoDownload.toDownload(eps, oldestFirst = false))
    }

    @Test
    fun playedEpisodesAreSkippedAndTheNextOneMovesUp() {
        val eps = listOf(ep("a", 1), ep("b", 2), ep("c", 3), ep("d", 4, played = true), ep("e", 5))
        assertEquals(listOf("e", "c", "b"), AutoDownload.toDownload(eps, oldestFirst = false))
    }

    @Test
    fun episodesAlreadyDownloadedOrQueuedAreNotFetchedAgain() {
        val eps = listOf(
            ep("a", 1),
            ep("b", 2, download = DownloadState.DONE),
            ep("c", 3, download = DownloadState.QUEUED),
            ep("d", 4)
        )
        assertEquals(listOf("d"), AutoDownload.toDownload(eps, oldestFirst = false))
    }

    @Test
    fun aSeriesHeardOldestFirstGetsItsNextEpisodes() {
        val eps = listOf(ep("a", 1, played = true), ep("b", 2), ep("c", 3), ep("d", 4), ep("e", 5))
        assertEquals(listOf("b", "c", "d"), AutoDownload.toDownload(eps, oldestFirst = true))
    }

    @Test
    fun nothingIsDownloadedWhenEverythingIsPlayed() {
        val eps = listOf(ep("a", 1, played = true), ep("b", 2, played = true))
        assertEquals(emptyList<String>(), AutoDownload.toDownload(eps, oldestFirst = false))
    }
}
