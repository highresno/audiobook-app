package no.highres.audiobook.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Bookmarks of a book or an episode, in one place, so the player's bookmark sheet works the same for both.
 * Episode bookmarks are shown as [Bookmark]s whose bookId is the episode's id.
 */
class Bookmarks(private val db: AppDatabase) {
    fun observe(itemId: String, isEpisode: Boolean): Flow<List<Bookmark>> = if (isEpisode) {
        db.episodeBookmarks().observe(itemId).map { list ->
            list.map {
                Bookmark(
                    id = it.id,
                    bookId = it.episodeId,
                    positionMs = it.positionMs,
                    note = it.note,
                    createdAt = it.createdAt
                )
            }
        }
    } else {
        db.bookmarks().observe(itemId)
    }

    /** Recent sheets' adds only: a sheet asks again within seconds (a turn of the phone), never hours later. */
    private val adding = object : LinkedHashMap<String, Deferred<Long>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<Long>>?): Boolean =
            size > MAX_REMEMBERED_ADDS
    }

    /**
     * Adds a bookmark at [positionMs] once per [token], however often it is asked for: the "Bookmark added" sheet
     * asks again when the phone turns, and must not leave a second bookmark behind. Each sheet brings its own
     * token, so adding at the same spot again later (after a delete, say) makes a new bookmark. A failed insert
     * is forgotten, so the next ask tries again. The answer is the bookmark's id.
     */
    fun addOnce(
        scope: CoroutineScope,
        token: String,
        itemId: String,
        isEpisode: Boolean,
        positionMs: Long
    ): Deferred<Long> = synchronized(adding) {
        adding[token]?.takeUnless { it.isCancelled }
            ?: scope.async { add(itemId, isEpisode, positionMs) }.also { adding[token] = it }
    }

    /** Returns the new bookmark's id, so a note can be added to it right away. */
    suspend fun add(itemId: String, isEpisode: Boolean, positionMs: Long): Long = if (isEpisode) {
        db.episodeBookmarks().insert(EpisodeBookmark(episodeId = itemId, positionMs = positionMs))
    } else {
        db.bookmarks().insert(Bookmark(bookId = itemId, positionMs = positionMs))
    }

    suspend fun setNote(id: Long, isEpisode: Boolean, note: String) {
        if (isEpisode) db.episodeBookmarks().setNote(id, note) else db.bookmarks().setNote(id, note)
    }

    suspend fun delete(id: Long, isEpisode: Boolean) {
        if (isEpisode) db.episodeBookmarks().delete(id) else db.bookmarks().delete(id)
    }

    private companion object {
        const val MAX_REMEMBERED_ADDS = 32
    }
}
