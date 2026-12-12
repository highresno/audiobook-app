package no.highres.audiobook.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY positionMs")
    fun observe(bookId: String): Flow<List<Bookmark>>

    /** Emits whenever a bookmark is added, removed or its note edited, so the library backup can follow. */
    @Query("SELECT id, positionMs, note FROM bookmarks ORDER BY id")
    fun observeChangeKey(): Flow<List<BookmarkKey>>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY positionMs")
    suspend fun forBook(bookId: String): List<Bookmark>

    @Insert
    suspend fun insert(bookmark: Bookmark): Long

    @Insert
    suspend fun insertAll(bookmarks: List<Bookmark>)

    @Query("UPDATE bookmarks SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)
}

/** The parts of a bookmark that go into the library backup. */
data class BookmarkKey(val id: Long, val positionMs: Long, val note: String)
