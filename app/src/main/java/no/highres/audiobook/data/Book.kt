package no.highres.audiobook.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class BookStatus { NOT_STARTED, IN_PROGRESS, FINISHED }

/**
 * Where the audio lives. LOCAL: phone only. UPLOAD_FAILED: phone only, the upload gave up and waits for Retry.
 * BACKED_UP: phone and Drive (verified). FREED: Drive only.
 */
enum class StorageState { LOCAL, UPLOADING, UPLOAD_FAILED, BACKED_UP, FREED, DOWNLOADING }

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
    val coverDrivePath: String? = null
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}
