package no.highres.audiobook.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Why a stretch of listening ended. */
enum class SessionEnd { PAUSED, SEEKED, SLEEP_TIMER, FINISHED, SWITCHED }

/**
 * One unbroken stretch of listening to a book or an episode: from pressing play (or a seek) to the next pause,
 * seek or end. [fromMs] and [toMs] are positions in the item; [startedAt] and [endedAt] are wall-clock times.
 * Feeds the listening stats and History (undo a mis-seek). Stays on the phone; it is not part of library.json.
 */
@Entity(tableName = "listen_sessions", indices = [Index("itemId"), Index("startedAt")])
data class ListenSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: String,
    val startedAt: Long,
    val endedAt: Long,
    val fromMs: Long,
    val toMs: Long,
    val endReason: SessionEnd
) {
    val listenedMs: Long get() = (endedAt - startedAt).coerceAtLeast(0)
}

/** A session with the title of its item, for the History list. Gone items are left out. */
data class SessionRow(
    val itemId: String,
    val title: String,
    val startedAt: Long,
    val endedAt: Long,
    val fromMs: Long,
    val toMs: Long,
    val endReason: SessionEnd
)

@Dao
interface ListenSessionDao {
    @Insert
    suspend fun insert(session: ListenSession): Long

    /**
     * Moves the end of a stretch that is still being listened to. A later end never goes back to an earlier one, so
     * checkpoints that land out of order can't shorten it.
     */
    @Query(
        "UPDATE listen_sessions SET endedAt = :endedAt, toMs = :toMs, endReason = :reason " +
            "WHERE id = :id AND endedAt <= :endedAt"
    )
    suspend fun extend(id: Long, endedAt: Long, toMs: Long, reason: SessionEnd)

    @Query("SELECT * FROM listen_sessions WHERE startedAt >= :since ORDER BY startedAt")
    fun observeSince(since: Long): Flow<List<ListenSession>>

    @Query(
        "SELECT s.itemId AS itemId, COALESCE(b.title, e.title) AS title, s.startedAt AS startedAt, " +
            "s.endedAt AS endedAt, s.fromMs AS fromMs, s.toMs AS toMs, s.endReason AS endReason " +
            "FROM listen_sessions s LEFT JOIN books b ON b.id = s.itemId LEFT JOIN episodes e ON e.id = s.itemId " +
            "WHERE s.startedAt >= :since AND (b.id IS NOT NULL OR e.id IS NOT NULL) ORDER BY s.startedAt"
    )
    fun observeRows(since: Long): Flow<List<SessionRow>>

    /**
     * Removes the newest "marked finished by hand" row of [itemId] (one with no listening in it), so marking a book
     * not finished again, or Undo, takes it back out of "finished this year".
     */
    @Query(
        "DELETE FROM listen_sessions WHERE id = (SELECT id FROM listen_sessions WHERE itemId = :itemId " +
            "AND endReason = :reason AND startedAt = endedAt ORDER BY endedAt DESC LIMIT 1)"
    )
    suspend fun deleteLastMark(itemId: String, reason: SessionEnd)

    /**
     * For an item finished by listening to its end: its newest [reason] row becomes [to], so the listening time
     * stays but the book no longer counts as finished. Returns 0 when that newest row is a hand mark (no listening),
     * which [deleteLastMark] removes instead.
     */
    @Query(
        "UPDATE listen_sessions SET endReason = :to WHERE id = (SELECT id FROM listen_sessions WHERE " +
            "itemId = :itemId AND endReason = :reason ORDER BY endedAt DESC LIMIT 1) AND startedAt < endedAt"
    )
    suspend fun reopenLastListened(itemId: String, reason: SessionEnd, to: SessionEnd): Int

    @Query("DELETE FROM listen_sessions WHERE startedAt < :before")
    suspend fun deleteBefore(before: Long)
}
