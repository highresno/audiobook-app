package no.highres.audiobook.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EpisodeBookmarkDao {
    @Query("SELECT * FROM episode_bookmarks WHERE episodeId = :episodeId ORDER BY positionMs")
    fun observe(episodeId: String): Flow<List<EpisodeBookmark>>

    @Query("SELECT * FROM episode_bookmarks WHERE episodeId = :episodeId ORDER BY positionMs")
    suspend fun of(episodeId: String): List<EpisodeBookmark>

    /** Emits when any bookmark in an episode is added, changed or removed, for library.json. */
    @Query("SELECT * FROM episode_bookmarks ORDER BY id")
    fun observeAll(): Flow<List<EpisodeBookmark>>

    @Insert
    suspend fun insert(bookmark: EpisodeBookmark): Long

    @Query("UPDATE episode_bookmarks SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String)

    @Query("DELETE FROM episode_bookmarks WHERE id = :id")
    suspend fun delete(id: Long)
}
