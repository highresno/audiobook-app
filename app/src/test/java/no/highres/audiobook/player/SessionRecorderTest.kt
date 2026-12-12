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
        override suspend fun insert(session: ListenSession) {
            saved += session
        }

        override fun observeSince(since: Long): Flow<List<ListenSession>> = emptyFlow()

        override fun observeRows(since: Long): Flow<List<SessionRow>> = emptyFlow()

        override suspend fun deleteBefore(before: Long) = Unit
    }
    private var now = 0L
    private val recorder = SessionRecorder(dao, CoroutineScope(Dispatchers.Unconfined)) { now }

    @Test
    fun playThenPauseIsOneSession() {
        recorder.start("b", 1_000)
        now = 60_000
        recorder.end(61_000, SessionEnd.PAUSED)
        assertEquals(listOf(ListenSession(0, "b", 0, 60_000, 1_000, 61_000, SessionEnd.PAUSED)), saved)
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
}
