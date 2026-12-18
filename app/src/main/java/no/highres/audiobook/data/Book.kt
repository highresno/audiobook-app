package no.highres.audiobook.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class BookStatus { NOT_STARTED, IN_PROGRESS, FINISHED }

/**
 * Where the audio lives. LOCAL: phone only. UPLOAD_FAILED: phone only, the upload gave up and waits for Retry.
 * BACKED_UP: phone and Drive (verified). FREED: Drive only.
 */
enum class StorageState {
    LOCAL,
    UPLOADING,
    UPLOAD_FAILED,
    BACKED_UP,
    FREED,
    DOWNLOADING;

    /** The book's audio is on the phone, so it can play. Freed and still-downloading books can't. */
    val hasAudio: Boolean get() = this != FREED && this != DOWNLOADING
}

@Entity(tableName = "books")
data class Book(
    @PrimaryKey val id: String,
    val title: String,
    val author: String = "",
    val series: String? = null,
    val seriesIndex: Double? = null,
    val coverPath: String? = null,
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val voiceBoost: Boolean = false,
    val status: BookStatus = BookStatus.NOT_STARTED,
    val storage: StorageState = StorageState.LOCAL,
    val driveFolderId: String? = null,
    val sourceKey: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long? = null,
    val pausedAt: Long? = null,
    val coverDriveId: String? = null,
    val coverDrivePath: String? = null,
    @ColumnInfo(defaultValue = "0") val mono: Boolean = false,
    @ColumnInfo(defaultValue = "0") val evenVolume: Boolean = false,
    /** [no.highres.audiobook.player.EqPreset.stored]. */
    @ColumnInfo(defaultValue = "0") val eqPreset: Int = 0,
    /** The catalogue's genre, which Automatic ambience reads. Editable. */
    val genre: String? = null,
    /** How loud the narration is (RMS, dBFS), measured on first play; null until then ([Loudness]). */
    val loudnessDb: Float? = null,
    /** [no.highres.audiobook.player.AmbienceChoice.stored]: null = never chosen, "off", or an ambience. */
    val ambience: String? = null,
    @ColumnInfo(defaultValue = "20") val ambienceVolume: Int = 20
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** Within this of the end, a book counts as listened to the end. */
const val BOOK_NEAR_END_MS = 60_000L

/**
 * The status of a book that is not (or no longer) finished: in progress once listened into, otherwise not
 * started. One rule for every "Mark not finished", from the book page and from the player alike.
 */
fun statusWhenNotFinished(positionMs: Long, durationMs: Long): BookStatus =
    if (positionMs > 0 && (durationMs <= 0 || positionMs < durationMs - BOOK_NEAR_END_MS)) {
        BookStatus.IN_PROGRESS
    } else {
        BookStatus.NOT_STARTED
    }
