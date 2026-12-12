package no.highres.audiobook.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A bookmark in a podcast episode, with an optional note. Kept apart from book bookmarks because it belongs to an
 * episode, and goes when the episode does (unfollowing removes them). Never in the Drive backup, like episodes.
 */
@Entity(
    tableName = "episode_bookmarks",
    foreignKeys = [ForeignKey(Episode::class, ["id"], ["episodeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("episodeId")]
)
data class EpisodeBookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val episodeId: String,
    val positionMs: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
