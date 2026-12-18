package no.highres.audiobook.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A followed RSS feed. Custom name, publisher and image win over the feed's. Speed and effects are per podcast. */
@Entity(tableName = "podcasts")
data class Podcast(
    @PrimaryKey val id: String,
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val imageUrl: String? = null,
    val customTitle: String? = null,
    val customImagePath: String? = null,
    val customImageDriveId: String? = null,
    val customImageDrivePath: String? = null,
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val voiceBoost: Boolean = false,
    val introSkipSec: Int = 0,
    val outroSkipSec: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val lastRefreshedAt: Long? = null,
    /** Episode list order on the podcast page: newest first (most podcasts) or oldest first (series to follow). */
    @ColumnInfo(defaultValue = "0") val oldestFirst: Boolean = false,
    @ColumnInfo(defaultValue = "0") val mono: Boolean = false,
    @ColumnInfo(defaultValue = "0") val evenVolume: Boolean = false,
    /** [no.highres.audiobook.player.EqPreset.stored]. */
    @ColumnInfo(defaultValue = "0") val eqPreset: Int = 0,
    /** Keep the next few unplayed episodes downloaded, over Wi-Fi ([no.highres.audiobook.podcast.AutoDownload]). */
    @ColumnInfo(defaultValue = "0") val autoDownload: Boolean = false,
    /** Post a notification when a refresh finds new episodes. */
    @ColumnInfo(defaultValue = "0") val notifyNew: Boolean = false,
    /** The listener's own name for the publisher, when the feed's is missing or wrong. */
    val customAuthor: String? = null,
    /** Place on the Podcasts tab, smallest first. The listener sets it by dragging; new podcasts go last. */
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    /** [no.highres.audiobook.player.AmbienceChoice.stored]: null or "off" = none, else a made sound. */
    val ambience: String? = null,
    @ColumnInfo(defaultValue = "20") val ambienceVolume: Int = 20
) {
    val shownTitle: String get() = customTitle?.takeIf { it.isNotBlank() } ?: title

    /** The publisher shown under the name. Blank when neither the listener nor the feed gave one. */
    val shownAuthor: String get() = customAuthor?.takeIf { it.isNotBlank() } ?: author.trim()

    /** A local file path or an https URL, for [no.highres.audiobook.ui.components.CoverImage]. */
    val artwork: String? get() = customImagePath ?: imageUrl
}

/** A podcast with how many of its episodes arrived since the listener last looked. */
data class PodcastWithNew(
    @Embedded val podcast: Podcast,
    val newCount: Int
)

/** The parts of a podcast that library.json keeps. */
data class PodcastBackupKey(
    val id: String,
    val feedUrl: String,
    val customTitle: String?,
    val customAuthor: String?,
    val customImagePath: String?,
    val speed: Float,
    val skipSilence: Boolean,
    val voiceBoost: Boolean,
    val introSkipSec: Int,
    val outroSkipSec: Int,
    val oldestFirst: Boolean,
    val mono: Boolean,
    val evenVolume: Boolean,
    val eqPreset: Int,
    val autoDownload: Boolean,
    val notifyNew: Boolean,
    val sortOrder: Int,
    val ambience: String?,
    val ambienceVolume: Int
)
