package no.highres.audiobook.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import no.highres.audiobook.data.ListenSession
import no.highres.audiobook.data.ListenSessionDao
import no.highres.audiobook.data.SessionEnd

/**
 * Writes one [ListenSession] for each unbroken stretch of playing. The engine tells it when playing starts and
 * stops and when the listener seeks while playing. While playing, [checkpoint] keeps the stretch's row up to date, so
 * a stretch survives the app being killed or updating itself. Main thread only, like the engine.
 */
class SessionRecorder(
    private val dao: ListenSessionDao,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private var itemId: String? = null
    private var lastItem: String? = null
    private var startedAt = 0L
    private var fromMs = 0L
    private var awakeMs: Long? = null

    /** The row of the open stretch, once a checkpoint has written it. */
    private var row: Deferred<Long>? = null

    /**
     * [sameStretch]: playing goes on after a sound from another app or a call, which says nothing about the listener
     * being awake, so the last sign of that is carried over.
     */
    fun start(item: String, positionMs: Long, sameStretch: Boolean = false) {
        awakeMs = if (sameStretch && item == lastItem) awakeMs ?: fromMs else null
        itemId = item
        lastItem = item
        startedAt = clock()
        fromMs = positionMs
        row = null
    }

    /**
     * The listener set or extended the sleep timer at [positionMs], so they were awake there. History's Go back
     * after the timer stopped returns to this place, not to where the stretch began.
     */
    fun awakeAt(positionMs: Long) {
        if (itemId != null) awakeMs = positionMs.coerceAtLeast(0)
    }

    /**
     * Saves the open stretch as it is now. The first call writes its row and later calls move its end, so a kill
     * loses at most the time since the last checkpoint. The engine calls this with every position save.
     */
    fun checkpoint(positionMs: Long) {
        val id = itemId ?: return
        val now = clock()
        if (now - startedAt < MIN_SESSION_MS) return
        write(id, now, positionMs.coerceAtLeast(0), SessionEnd.PAUSED)
    }

    fun end(positionMs: Long, reason: SessionEnd) {
        val id = itemId ?: return
        itemId = null
        val now = clock()
        // A tap on play and pause right away is not listening.
        if (now - startedAt < MIN_SESSION_MS && reason != SessionEnd.FINISHED && row == null) return
        write(id, now, positionMs.coerceAtLeast(0), reason)
        row = null
    }

    private fun write(id: String, now: Long, toMs: Long, reason: SessionEnd) {
        val written = row
        if (written == null) {
            val session = ListenSession(
                itemId = id,
                startedAt = startedAt,
                endedAt = now,
                fromMs = fromMs,
                toMs = toMs,
                endReason = reason,
                awakeMs = awakeMs
            )
            row = scope.async { dao.insert(session) }
        } else {
            val awake = awakeMs
            scope.launch { dao.extend(written.await(), now, toMs, reason, awake) }
        }
    }

    /** A book marked not finished again (or the Undo of "Mark finished") no longer counts as finished. */
    fun unfinishedByHand(item: String) {
        scope.launch { dao.deleteLastMark(item, SessionEnd.FINISHED) }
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
