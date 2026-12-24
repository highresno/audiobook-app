package no.highres.audiobook.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** NONE: streamed. QUEUED/DOWNLOADING: on its way to the phone. DONE: plays from [Episode.localPath]. */
enum class DownloadState { NONE, QUEUED, DOWNLOADING, DONE }

/** One item of a podcast feed. Streamed unless downloaded. Never stored in Drive. */
@Entity(
    tableName = "episodes",
    foreignKeys = [ForeignKey(Podcast::class, ["id"], ["podcastId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("podcastId")]
)
data class Episode(
    @PrimaryKey val id: String,
    val podcastId: String,
    val guid: String,
    val title: String,
    val publishedAt: Long,
    val audioUrl: String,
    val mimeType: String? = null,
    val sizeBytes: Long = 0,
    val durationMs: Long = 0,
    val imageUrl: String? = null,
    val positionMs: Long = 0,
    val played: Boolean = false,
    val isNew: Boolean = false,
    val lastPlayedAt: Long? = null,
    val pausedAt: Long? = null,
    val download: DownloadState = DownloadState.NONE,
    val localPath: String? = null,
    /** The feed's `podcast:chapters` link (JSON chapters), if any. */
    val chaptersUrl: String? = null,
    /** The feed's best `podcast:transcript` link and its type, if any. */
    val transcriptUrl: String? = null,
    val transcriptType: String? = null,
    /** When the listener marked it a favourite; null when it is not one. Newest favourite first in Favourites. */
    val favouritedAt: Long? = null,
    /** The download was made by "Download new episodes", so the app may take it away again by itself. */
    @ColumnInfo(defaultValue = "0") val autoDownloaded: Boolean = false,
    /** The listener removed or cancelled its download: "Download new episodes" leaves it alone from then on. */
    @ColumnInfo(defaultValue = "0") val downloadDeclined: Boolean = false,
    /** The start of the feed's own text about the episode, or "" when it has none. */
    @ColumnInfo(defaultValue = "''") val description: String = ""
) {
    val isFavourite: Boolean get() = favouritedAt != null
}
