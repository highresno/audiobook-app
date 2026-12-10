package no.highres.audiobook.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY positionMs")
    fun observe(bookId: String): Flow<List<Bookmark>>

    /** Changes whenever a bookmark is added, removed or its note edited. */
    @Query("SELECT COUNT(*) * 1000003 + COALESCE(SUM(LENGTH(note) + positionMs), 0) FROM bookmarks")
    fun observeChangeKey(): Flow<Long>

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
