package no.highres.audiobook.player

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no.highres.audiobook.data.QueueDao
import no.highres.audiobook.data.QueueEntry
import no.highres.audiobook.data.QueueItem

/** Up next: one queue that mixes books and episodes. What plays when the current item ends. */
class UpNext(private val dao: QueueDao) {
    // Adds and moves read the queue and then write it: one at a time, so quick taps never mix up the order.
    private val lock = Mutex()
    val entries: Flow<List<QueueEntry>> = dao.observeEntries()
    val ids: Flow<List<String>> = dao.observeIds()

    /** Adds to the end. Something already in Up next stays where it is. */
    suspend fun add(itemId: String) = lock.withLock { addLocked(itemId) }

    private suspend fun addLocked(itemId: String) =
        dao.insert(QueueItem(itemId = itemId, position = dao.lastPosition() + 1))

    // Under the lock too: a remove landing between a move's read and write would otherwise be undone by it.
    suspend fun remove(itemId: String) = lock.withLock { dao.remove(itemId) }

    /** Undo of a remove: [itemId] goes back to place [index] in the list the sheet shows. */
    suspend fun putBack(itemId: String, index: Int) = lock.withLock {
        if (itemId in dao.ids()) return@withLock
        addLocked(itemId)
        dao.removeGone()
        val ids = dao.ids()
        // The item went away meanwhile (its book deleted): nothing left to place.
        if (ids.isEmpty()) return@withLock
        val moved = QueueOrder.move(ids, ids.lastIndex, index.coerceIn(0, ids.lastIndex))
        if (moved != ids) dao.replaceAll(moved)
    }

    /** Clean-up for when a book is deleted or a podcast unfollowed. */
    suspend fun removeGone() = lock.withLock { dao.removeGone() }

    /** Adds the item, or takes it out if it is already queued. */
    suspend fun toggle(itemId: String) = lock.withLock {
        if (itemId in dao.ids()) dao.remove(itemId) else addLocked(itemId)
    }

    /** [from] and [to] are places in the list the sheet shows, which never has gone items in it. */
    suspend fun move(from: Int, to: Int) = lock.withLock {
        dao.removeGone()
        val ids = dao.ids()
        val moved = QueueOrder.move(ids, from, to)
        if (moved != ids) dao.replaceAll(moved)
    }

    /**
     * Takes the first item that [tryPlay] manages to start out of Up next. Items it can't play now (a book that is
     * only in Google Drive) are skipped but stay queued, as Play now in the sheet does, so nothing the listener
     * chose silently disappears. [endedId], the item that just ended, is taken out instead of started over.
     * Returns false when nothing could be played.
     */
    suspend fun playNext(endedId: String? = null, tryPlay: suspend (String) -> Boolean): Boolean {
        // The queue is read and trimmed under the lock; starting playback is not, so a slow load never holds it.
        val candidates = lock.withLock {
            dao.removeGone()
            val (candidates, done) = QueueOrder.afterEnd(dao.ids(), endedId)
            done.forEach { dao.remove(it) }
            candidates
        }
        for (id in candidates) {
            if (tryPlay(id)) {
                lock.withLock { dao.remove(id) }
                return true
            }
        }
        return false
    }
}
