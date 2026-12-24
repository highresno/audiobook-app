package no.highres.audiobook.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import no.highres.audiobook.data.ListenSession
import no.highres.audiobook.data.ListenSessionDao
import no.highres.audiobook.data.SessionEnd
import no.highres.audiobook.data.SessionRow
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionRecorderTest {
    private val saved = mutableListOf<ListenSession>()
    private val dao = object : ListenSessionDao {
        override suspend fun insert(session: ListenSession): Long {
            saved += session.copy(id = saved.size + 1L)
            return saved.size.toLong()
        }

        override suspend fun extend(id: Long, endedAt: Long, toMs: Long, reason: SessionEnd, awakeMs: Long?) {
            val i = saved.indexOfFirst { it.id == id }
            if (i >= 0 && saved[i].endedAt <= endedAt) {
                saved[i] = saved[i].copy(endedAt = endedAt, toMs = toMs, endReason = reason, awakeMs = awakeMs)
            }
        }

        override fun observeSince(since: Long): Flow<List<ListenSession>> = emptyFlow()

        override fun observeRows(since: Long): Flow<List<SessionRow>> = emptyFlow()

        override suspend fun deleteLastMark(itemId: String, reason: SessionEnd) {
            saved.filter { it.itemId == itemId && it.endReason == reason && it.startedAt == it.endedAt }
                .maxByOrNull { it.endedAt }
                ?.let { saved.remove(it) }
        }

        override suspend fun deleteBefore(before: Long) = Unit
    }
    private var now = 0L
    private val recorder = SessionRecorder(dao, CoroutineScope(Dispatchers.Unconfined)) { now }

    @Test
    fun playThenPauseIsOneSession() {
        recorder.start("b", 1_000)
        now = 60_000
        recorder.end(61_000, SessionEnd.PAUSED)
        assertEquals(listOf(ListenSession(1, "b", 0, 60_000, 1_000, 61_000, SessionEnd.PAUSED)), saved)
    }

    @Test
    fun aSeekWhilePlayingSplitsTheSession() {
        recorder.start("b", 0)
        now = 30_000
        recorder.seeked(30_000, 600_000)
        now = 40_000
        recorder.end(610_000, SessionEnd.PAUSED)
        assertEquals(listOf(SessionEnd.SEEKED, SessionEnd.PAUSED), saved.map { it.endReason })
        assertEquals(600_000L, saved[1].fromMs)
    }

    @Test
    fun aSeekRightAfterPlayMovesTheStartInstead() {
        recorder.start("b", 100_000)
        now = 500
        recorder.seeked(100_500, 70_000)
        now = 10_000
        recorder.end(80_000, SessionEnd.PAUSED)
        assertEquals(1, saved.size)
        assertEquals(70_000L, saved.single().fromMs)
    }

    @Test
    fun aTapOnPlayAndPauseIsNotSaved() {
        recorder.start("b", 0)
        now = 500
        recorder.end(500, SessionEnd.PAUSED)
        assertEquals(emptyList<ListenSession>(), saved)
    }

    @Test
    fun checkpointsKeepAStretchThatIsNeverEnded() {
        recorder.start("b", 0)
        now = 5_000
        recorder.checkpoint(5_000)
        now = 10_000
        recorder.checkpoint(10_000)
        // The app is killed here: end() never comes, but the stretch is saved up to the last checkpoint.
        assertEquals(listOf(ListenSession(1, "b", 0, 10_000, 0, 10_000, SessionEnd.PAUSED)), saved)
    }

    @Test
    fun endAfterCheckpointsUpdatesTheSameRow() {
        recorder.start("b", 0)
        now = 5_000
        recorder.checkpoint(5_000)
        now = 9_000
        recorder.end(9_000, SessionEnd.SLEEP_TIMER)
        assertEquals(listOf(ListenSession(1, "b", 0, 9_000, 0, 9_000, SessionEnd.SLEEP_TIMER)), saved)
    }

    @Test
    fun aCheckpointRightAfterPlayWritesNothing() {
        recorder.start("b", 0)
        now = 1_000
        recorder.checkpoint(1_000)
        assertEquals(emptyList<ListenSession>(), saved)
    }

    @Test
    fun aSeekAfterACheckpointStartsANewRow() {
        recorder.start("b", 0)
        now = 5_000
        recorder.checkpoint(5_000)
        now = 30_000
        recorder.seeked(30_000, 600_000)
        now = 40_000
        recorder.end(610_000, SessionEnd.PAUSED)
        assertEquals(2, saved.size)
        assertEquals(SessionEnd.SEEKED, saved[0].endReason)
        assertEquals(30_000L, saved[0].endedAt)
        assertEquals(600_000L, saved[1].fromMs)
    }

    @Test
    fun undoingMarkFinishedTakesTheBookOutOfTheStatsAgain() {
        now = 5_000
        recorder.finishedByHand("b", 9_000)
        assertEquals(1, saved.count { it.endReason == SessionEnd.FINISHED })
        recorder.unfinishedByHand("b")
        assertEquals(0, saved.count { it.endReason == SessionEnd.FINISHED })
    }

    @Test
    fun undoingNeverRemovesABookListenedToTheEnd() {
        recorder.start("b", 0)
        now = 60_000
        recorder.end(60_000, SessionEnd.FINISHED)
        recorder.unfinishedByHand("b")
        assertEquals(1, saved.count { it.endReason == SessionEnd.FINISHED })
    }

    @Test
    fun theLastSignOfBeingAwakeIsKeptWithTheStretch() {
        recorder.start("b", 0)
        now = 10_000
        recorder.checkpoint(10_000)
        recorder.awakeAt(12_000)
        now = 60_000
        recorder.end(60_000, SessionEnd.SLEEP_TIMER)
        assertEquals(12_000L, saved.single().awakeMs)

        // The next stretch starts without one.
        recorder.start("b", 60_000)
        now = 90_000
        recorder.end(90_000, SessionEnd.PAUSED)
        assertEquals(null, saved.last().awakeMs)
    }

    @Test
    fun aSoundFromAnotherAppKeepsTheLastSignOfBeingAwake() {
        recorder.start("b", 0)
        recorder.awakeAt(5_000)
        now = 20_000
        recorder.end(20_000, SessionEnd.PAUSED)
        recorder.start("b", 20_000, sameStretch = true)
        now = 60_000
        recorder.end(60_000, SessionEnd.SLEEP_TIMER)
        assertEquals(5_000L, saved.last().awakeMs)
    }
}
