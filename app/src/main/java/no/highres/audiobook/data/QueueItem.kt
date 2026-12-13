package no.highres.audiobook.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * One entry in Up next. [itemId] is a book id or an episode id (episode ids carry their own prefix), so one queue
 * mixes both. Lower [position] plays first.
 */
@Entity(tableName = "queue_items", indices = [Index(value = ["itemId"], unique = true)])
data class QueueItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: String,
    val position: Int
)

/** A row of the Up next sheet: the queued item with what the row shows. Gone items are left out. */
data class QueueEntry(
    val itemId: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    /** Audio not yet heard, or null when the length isn't known yet (a stream that hasn't told it). */
    val remainingMs: Long?,
    /** The item's own listening speed; the row shows time left at it (`timeLeftMs`). */
    val speed: Float,
    val isEpisode: Boolean
)

@Dao
interface QueueDao {
    @Query(
        "SELECT q.itemId AS itemId, COALESCE(b.title, e.title) AS title, " +
            "COALESCE(b.author, p.customTitle, p.title, '') AS subtitle, " +
            "COALESCE(b.coverPath, p.customImagePath, e.imageUrl, p.imageUrl) AS artwork, " +
            "CASE WHEN COALESCE(b.durationMs, e.durationMs, 0) > 0 " +
            "THEN MAX(0, COALESCE(b.durationMs - b.positionMs, e.durationMs - e.positionMs)) END AS remainingMs, " +
            "COALESCE(b.speed, p.speed, 1.0) AS speed, " +
            "(e.id IS NOT NULL) AS isEpisode " +
            "FROM queue_items q LEFT JOIN books b ON b.id = q.itemId " +
            "LEFT JOIN episodes e ON e.id = q.itemId LEFT JOIN podcasts p ON p.id = e.podcastId " +
            "WHERE b.id IS NOT NULL OR e.id IS NOT NULL ORDER BY q.position"
    )
    fun observeEntries(): Flow<List<QueueEntry>>

    @Query("SELECT itemId FROM queue_items ORDER BY position")
    fun observeIds(): Flow<List<String>>

    @Query("SELECT itemId FROM queue_items ORDER BY position")
    suspend fun ids(): List<String>

    @Query("SELECT COALESCE(MAX(position), -1) FROM queue_items")
    suspend fun lastPosition(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: QueueItem)

    @Query("DELETE FROM queue_items WHERE itemId = :itemId")
    suspend fun remove(itemId: String)

    @Query("DELETE FROM queue_items")
    suspend fun clear()

    /** Drops rows whose book or episode is gone (deleted, or its podcast unfollowed). */
    @Query(
        "DELETE FROM queue_items WHERE itemId NOT IN (SELECT id FROM books) " +
            "AND itemId NOT IN (SELECT id FROM episodes)"
    )
    suspend fun removeGone()

    @Insert
    suspend fun insertAll(items: List<QueueItem>)

    /** Writes the whole queue in a new order. */
    @Transaction
    suspend fun replaceAll(ids: List<String>) {
        clear()
        insertAll(ids.mapIndexed { i, id -> QueueItem(itemId = id, position = i) })
    }
}
