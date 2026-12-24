package no.highres.audiobook.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import no.highres.audiobook.player.FileDurations

@Dao
interface BookDao {
    /** Finished books whose audio is both on the phone and in Drive, with the room they take: they can be freed. */
    @Query(
        "SELECT b.id AS id, b.title AS title, SUM(f.sizeBytes) AS bytes FROM books b JOIN book_files f " +
            "ON f.bookId = b.id WHERE b.status = 'FINISHED' AND b.storage = 'BACKED_UP' GROUP BY b.id"
    )
    fun observeFreeable(): Flow<List<FreeableBook>>

    @Query("SELECT * FROM books ORDER BY COALESCE(lastPlayedAt, 0) DESC, addedAt DESC")
    fun observeAll(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE id = :id")
    fun observe(id: String): Flow<Book?>

    /**
     * Emits when anything that goes into library.json changes. Positions are left out, so listening does not
     * rewrite the backup every few seconds; [BACKUP_POSITION_EVERY_MS] buckets of lastPlayedAt still let the
     * place you are at reach Drive about every half hour while listening.
     */
    @Query(
        "SELECT id, title, author, series, seriesIndex, coverPath, durationMs, speed, skipSilence, voiceBoost, " +
            "mono, evenVolume, eqPreset, genre, ambience, ambienceVolume, " +
            "status, storage, driveFolderId, (COALESCE(lastPlayedAt, 0) / $BACKUP_POSITION_EVERY_MS) AS playedBucket " +
            "FROM books ORDER BY id"
    )
    fun observeBackupKey(): Flow<List<BookBackupKey>>

    /** Emits when chapter names change (they go into library.json). */
    @Query("SELECT bookId, `index`, title FROM chapters ORDER BY bookId, `index`")
    fun observeChapterKey(): Flow<List<ChapterKey>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: String): Book?

    @Query("SELECT * FROM books WHERE sourceKey = :key LIMIT 1")
    suspend fun findBySource(key: String): Book?

    /**
     * The unfinished book listened to most recently that has its audio on the phone (not freed, not downloading).
     * A finished book is left out, so a headset's Play never restarts it and undoes its Finished mark.
     */
    @Query(
        "SELECT * FROM books WHERE lastPlayedAt IS NOT NULL AND storage NOT IN ('FREED', 'DOWNLOADING') " +
            "AND status != 'FINISHED' ORDER BY lastPlayedAt DESC LIMIT 1"
    )
    suspend fun lastPlayedWithAudio(): Book?

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index`")
    fun observeChapters(bookId: String): Flow<List<Chapter>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index`")
    suspend fun chapters(bookId: String): List<Chapter>

    @Query("SELECT * FROM book_files WHERE bookId = :bookId ORDER BY `index`")
    suspend fun files(bookId: String): List<BookFile>

    // ABORT, not REPLACE: replacing a row deletes it first, and the cascade would wipe its files and bookmarks.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBook(book: Book)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFiles(files: List<BookFile>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<Chapter>)

    @Transaction
    suspend fun insertImported(book: Book, files: List<BookFile>, chapters: List<Chapter>) {
        insertBook(book)
        insertFiles(files)
        insertChapters(chapters)
    }

    @Update
    suspend fun update(book: Book)

    @Query("UPDATE chapters SET title = :title WHERE bookId = :bookId AND `index` = :index")
    suspend fun renameChapter(bookId: String, index: Int, title: String)

    /**
     * Saves where the listener is. A book that was not started becomes in progress. Finished stays finished: only
     * the player decides when listening again makes it in progress, so a "Mark finished" is never undone here.
     */
    @Query(
        "UPDATE books SET positionMs = :positionMs, lastPlayedAt = :now, " +
            "status = CASE WHEN status = 'NOT_STARTED' THEN 'IN_PROGRESS' ELSE status END WHERE id = :id"
    )
    suspend fun savePosition(id: String, positionMs: Long, now: Long)

    @Query("UPDATE books SET positionMs = :positionMs WHERE id = :id")
    suspend fun setPosition(id: String, positionMs: Long)

    @Query("UPDATE books SET pausedAt = :at WHERE id = :id")
    suspend fun setPausedAt(id: String, at: Long?)

    @Query(
        "UPDATE books SET speed = :speed, skipSilence = :skipSilence, voiceBoost = :voiceBoost, mono = :mono, " +
            "evenVolume = :evenVolume, eqPreset = :eqPreset WHERE id = :id"
    )
    suspend fun saveAudio(
        id: String,
        speed: Float,
        skipSilence: Boolean,
        voiceBoost: Boolean,
        mono: Boolean,
        evenVolume: Boolean,
        eqPreset: Int
    )

    @Query("UPDATE books SET ambience = :ambience, ambienceVolume = :volume WHERE id = :id")
    suspend fun setAmbience(id: String, ambience: String?, volume: Int)

    @Query("UPDATE books SET genre = :genre WHERE id = :id")
    suspend fun setGenre(id: String, genre: String?)

    @Query("UPDATE books SET loudnessDb = :db WHERE id = :id")
    suspend fun setLoudness(id: String, db: Float)

    /** Books whose genre was never looked up, for the one-time fill ([no.highres.audiobook.metadata.GenreFill]). */
    @Query("SELECT * FROM books WHERE genre IS NULL")
    suspend fun withoutGenre(): List<Book>

    @Query("UPDATE books SET status = :status WHERE id = :id")
    suspend fun setStatus(id: String, status: BookStatus)

    @Query("UPDATE books SET coverPath = :path WHERE id = :id")
    suspend fun setCover(id: String, path: String?)

    @Query(
        "UPDATE books SET title = :title, author = :author, series = :series, seriesIndex = :seriesIndex " +
            "WHERE id = :id"
    )
    suspend fun setDetails(id: String, title: String, author: String, series: String?, seriesIndex: Double?)

    @Query("UPDATE book_files SET durationMs = :durationMs WHERE bookId = :bookId AND `index` = :index")
    suspend fun setFileDuration(bookId: String, index: Int, durationMs: Long)

    @Query("UPDATE books SET durationMs = :durationMs WHERE id = :id")
    suspend fun setDuration(id: String, durationMs: Long)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChapters(bookId: String)

    @Query("UPDATE chapters SET startMs = :startMs, endMs = :endMs WHERE bookId = :bookId AND `index` = :index")
    suspend fun setChapterTimes(bookId: String, index: Int, startMs: Long, endMs: Long)

    @Query("SELECT id, positionMs FROM bookmarks WHERE bookId = :bookId")
    suspend fun bookmarkPositions(bookId: String): List<SavedSpot>

    @Query("UPDATE bookmarks SET positionMs = :positionMs WHERE id = :id")
    suspend fun setBookmarkPosition(id: Long, positionMs: Long)

    @Query("SELECT id, fromMs, toMs FROM listen_sessions WHERE itemId = :bookId")
    suspend fun sessionSpans(bookId: String): List<SavedSpan>

    @Query("UPDATE listen_sessions SET fromMs = :fromMs, toMs = :toMs WHERE id = :id")
    suspend fun setSessionSpan(id: Long, fromMs: Long, toMs: Long)

    /**
     * File lengths measured by the player replace the ones read at import. Chapters, bookmarks and History move
     * with them, so each keeps pointing at the same spot in the audio.
     */
    @Transaction
    suspend fun saveLearnedDurations(bookId: String, fileDurationsMs: List<Long>, chapters: List<Chapter>) {
        val old = files(bookId).map { it.durationMs }
        if (old.size == fileDurationsMs.size && old != fileDurationsMs) {
            bookmarkPositions(bookId).forEach {
                setBookmarkPosition(it.id, FileDurations.remap(old, fileDurationsMs, it.positionMs))
            }
            sessionSpans(bookId).forEach {
                setSessionSpan(
                    it.id,
                    FileDurations.remap(old, fileDurationsMs, it.fromMs),
                    FileDurations.remap(old, fileDurationsMs, it.toMs)
                )
            }
        }
        fileDurationsMs.forEachIndexed { i, d -> setFileDuration(bookId, i, d) }
        setDuration(bookId, fileDurationsMs.sum())
        if (chapters.size == chapters(bookId).size) {
            // Times only: a chapter renamed meanwhile keeps its new name.
            chapters.forEach { setChapterTimes(bookId, it.index, it.startMs, it.endMs) }
        } else {
            // Chapters that ended up with no length were dropped and the rest numbered again.
            deleteChapters(bookId)
            insertChapters(chapters)
        }
    }

    @Query("SELECT * FROM books")
    suspend fun all(): List<Book>

    @Query("SELECT * FROM books WHERE storage = 'LOCAL'")
    suspend fun localOnly(): List<Book>

    @Query("UPDATE books SET storage = :storage WHERE id = :id")
    suspend fun setStorage(id: String, storage: StorageState)

    @Query("UPDATE books SET driveFolderId = :folderId WHERE id = :id")
    suspend fun setDriveFolder(id: String, folderId: String)

    @Query("UPDATE books SET coverDriveId = :driveId, coverDrivePath = :path WHERE id = :id")
    suspend fun setCoverDrive(id: String, driveId: String?, path: String?)

    @Query("UPDATE book_files SET md5 = :md5 WHERE bookId = :bookId AND `index` = :index")
    suspend fun setFileMd5(bookId: String, index: Int, md5: String)

    @Query("UPDATE book_files SET uploadSessionUri = :uri WHERE bookId = :bookId AND `index` = :index")
    suspend fun setUploadSession(bookId: String, index: Int, uri: String?)

    @Query(
        "UPDATE book_files SET driveFileId = :driveId, uploadSessionUri = NULL WHERE bookId = :bookId AND `index` = :index"
    )
    suspend fun setFileDriveId(bookId: String, index: Int, driveId: String)

    @Query("SELECT id FROM books")
    suspend fun allIds(): List<String>

    /** What identifies each book's audio across installs (empty for books from before it was kept). */
    @Query("SELECT sourceKey FROM books WHERE sourceKey != ''")
    suspend fun allSourceKeys(): List<String>

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: String)
}

/** How often, while listening, the position alone is worth a new library.json. */
const val BACKUP_POSITION_EVERY_MS = 1_800_000L

/** The parts of a book that go into library.json, without the position that changes while listening. */
data class BookBackupKey(
    val id: String,
    val title: String,
    val author: String,
    val series: String?,
    val seriesIndex: Double?,
    val coverPath: String?,
    val durationMs: Long,
    val speed: Float,
    val skipSilence: Boolean,
    val voiceBoost: Boolean,
    val mono: Boolean,
    val evenVolume: Boolean,
    val eqPreset: Int,
    val genre: String?,
    val ambience: String?,
    val ambienceVolume: Int,
    val status: BookStatus,
    val storage: StorageState,
    val driveFolderId: String?,
    val playedBucket: Long
)

data class ChapterKey(val bookId: String, val index: Int, val title: String)

/** A bookmark's place, for moving it when file lengths are corrected. */
data class SavedSpot(val id: Long, val positionMs: Long)

/** A History entry's span, for moving it when file lengths are corrected. */
data class SavedSpan(val id: Long, val fromMs: Long, val toMs: Long)

/** A finished book that can leave the phone, and how much room it takes. */
data class FreeableBook(val id: String, val title: String, val bytes: Long)
