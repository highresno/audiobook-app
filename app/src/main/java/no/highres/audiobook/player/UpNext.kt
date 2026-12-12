package no.highres.audiobook.player

import kotlinx.coroutines.flow.Flow
import no.highres.audiobook.data.QueueDao
import no.highres.audiobook.data.QueueEntry
import no.highres.audiobook.data.QueueItem

/** Up next: one queue that mixes books and episodes. What plays when the current item ends. */
class UpNext(private val dao: QueueDao) {
    val entries: Flow<List<QueueEntry>> = dao.observeEntries()
    val ids: Flow<List<String>> = dao.observeIds()

    /** Adds to the end. Something already in Up next stays where it is. */
    suspend fun add(itemId: String) = dao.insert(QueueItem(itemId = itemId, position = dao.lastPosition() + 1))

    suspend fun remove(itemId: String) = dao.remove(itemId)

    /** Adds the item, or takes it out if it is already queued. */
    suspend fun toggle(itemId: String) {
        if (itemId in dao.ids()) remove(itemId) else add(itemId)
    }

    suspend fun move(from: Int, to: Int) {
        val ids = dao.ids()
        val moved = QueueOrder.move(ids, from, to)
        if (moved != ids) dao.replaceAll(moved)
    }

    /**
     * Takes the first item that [tryPlay] manages to start out of Up next, dropping any it can't play on the way
     * (for example a book that is only in Drive). Returns false when nothing could be played.
     */
    suspend fun playNext(tryPlay: suspend (String) -> Boolean): Boolean {
        for (id in dao.ids()) {
            dao.remove(id)
            if (tryPlay(id)) return true
        }
        return false
    }
}
