package no.highres.audiobook.podcast

import no.highres.audiobook.data.DownloadState
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoDownloadTest {
    private fun ep(id: String, day: Long, played: Boolean = false, download: DownloadState = DownloadState.NONE) =
        AutoDownload.Candidate(id, played, day * 86_400_000L, download)

    private fun auto(id: String, day: Long, wanted: Boolean = false) =
        AutoDownload.Candidate(id, false, day * 86_400_000L, DownloadState.DONE, automatic = true, wanted = wanted)

    private fun download(eps: List<AutoDownload.Candidate>, oldestFirst: Boolean = false) =
        AutoDownload.plan(eps, oldestFirst).download

    @Test
    fun theNewestThreeUnplayedAreDownloaded() {
        val eps = listOf(ep("a", 1), ep("b", 2), ep("c", 3), ep("d", 4), ep("e", 5))
        assertEquals(listOf("e", "d", "c"), download(eps))
    }

    @Test
    fun playedEpisodesAreSkippedAndTheNextOneMovesUp() {
        val eps = listOf(ep("a", 1), ep("b", 2), ep("c", 3), ep("d", 4, played = true), ep("e", 5))
        assertEquals(listOf("e", "c", "b"), download(eps))
    }

    @Test
    fun episodesAlreadyDownloadedOrQueuedAreNotFetchedAgain() {
        val eps = listOf(
            ep("a", 1),
            ep("b", 2, download = DownloadState.DONE),
            ep("c", 3, download = DownloadState.QUEUED),
            ep("d", 4)
        )
        assertEquals(listOf("d"), download(eps))
    }

    @Test
    fun aSeriesHeardOldestFirstGetsItsNextEpisodes() {
        val eps = listOf(ep("a", 1, played = true), ep("b", 2), ep("c", 3), ep("d", 4), ep("e", 5))
        assertEquals(listOf("b", "c", "d"), download(eps, oldestFirst = true))
    }

    @Test
    fun nothingIsDownloadedWhenEverythingIsPlayed() {
        val eps = listOf(ep("a", 1, played = true), ep("b", 2, played = true))
        assertEquals(emptyList<String>(), download(eps))
    }

    @Test
    fun aDownloadTheListenerRemovedStaysAwayAndPullsInNoOther() {
        val eps = listOf(ep("a", 1), ep("b", 2), ep("c", 3), ep("d", 4).copy(declined = true))
        assertEquals(listOf("c", "b"), download(eps))
    }

    @Test
    fun olderAutomaticDownloadsLeaveWhenNewOnesArrive() {
        val eps = listOf(auto("a", 1), auto("b", 2), auto("c", 3), ep("d", 4))
        assertEquals(AutoDownload.Plan(download = listOf("d"), remove = listOf("a")), AutoDownload.plan(eps, false))
    }

    @Test
    fun aDownloadTheListenerAskedForOrStillWantsStays() {
        val eps = listOf(
            ep("a", 1, download = DownloadState.DONE),
            auto("b", 2, wanted = true),
            auto("c", 3),
            auto("d", 4),
            auto("e", 5)
        )
        assertEquals(emptyList<String>(), AutoDownload.plan(eps, false).remove)
    }
}
