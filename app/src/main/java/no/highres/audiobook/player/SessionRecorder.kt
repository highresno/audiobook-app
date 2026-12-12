package no.highres.audiobook.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import no.highres.audiobook.data.ListenSession
import no.highres.audiobook.data.ListenSessionDao
import no.highres.audiobook.data.SessionEnd

/**
 * Writes one [ListenSession] for each unbroken stretch of playing. The engine tells it when playing starts and
 * stops and when the listener seeks while playing. Main thread only, like the engine.
 */
class SessionRecorder(
    private val dao: ListenSessionDao,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private var itemId: String? = null
    private var startedAt = 0L
    private var fromMs = 0L

    fun start(item: String, positionMs: Long) {
        itemId = item
        startedAt = clock()
        fromMs = positionMs
    }

    fun end(positionMs: Long, reason: SessionEnd) {
        val id = itemId ?: return
        itemId = null
        val now = clock()
        // A tap on play and pause right away is not listening.
        if (now - startedAt < MIN_SESSION_MS && reason != SessionEnd.FINISHED) return
        val session = ListenSession(
            itemId = id,
            startedAt = startedAt,
            endedAt = now,
            fromMs = fromMs,
            toMs = positionMs.coerceAtLeast(0),
            endReason = reason
        )
        scope.launch { dao.insert(session) }
    }

    /** A book marked finished from a menu counts as finished in the stats, like one listened to the end. */
    fun finishedByHand(item: String, positionMs: Long) {
        val now = clock()
        val pos = positionMs.coerceAtLeast(0)
        scope.launch {
            dao.insert(
                ListenSession(
                    itemId = item,
                    startedAt = now,
                    endedAt = now,
                    fromMs = pos,
                    toMs = pos,
                    endReason = SessionEnd.FINISHED
                )
            )
        }
    }

    /** A seek while playing ends one stretch and starts the next one at the new place. */
    fun seeked(fromPositionMs: Long, toPositionMs: Long) {
        val id = itemId ?: return
        if (clock() - startedAt < MIN_SESSION_MS) {
            // Smart rewind or a quick correction right after pressing play: the stretch simply starts here.
            fromMs = toPositionMs
            return
        }
        end(fromPositionMs, SessionEnd.SEEKED)
        start(id, toPositionMs)
    }

    private companion object {
        const val MIN_SESSION_MS = 2_000L
    }
}
