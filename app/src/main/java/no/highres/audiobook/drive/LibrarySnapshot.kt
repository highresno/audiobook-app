package no.highres.audiobook.drive

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import no.highres.audiobook.player.NightSleep

/** Everything needed to rebuild the library from Drive. Stored as `library.json` in the Lydbøker folder. */
@Serializable
data class LibrarySnapshot(
    val version: Int = LibrarySnapshotJson.VERSION,
    val savedAt: Long,
    val books: List<SnapshotBook>,
    /** Followed podcasts with their own names, images, settings and favourite episodes. Never episode audio. */
    val podcasts: List<SnapshotPodcast> = emptyList(),
    /** The You tab's choices. Missing in files from before they were backed up. */
    val settings: SnapshotSettings? = null,
    /** Which install wrote this file (a random id per install). Null in files from before it was recorded. */
    val installId: String? = null,
    /**
     * Books and podcasts deliberately deleted or unsubscribed on a phone, kept for a while so a merge with another
     * phone's library.json never brings them back. Older app versions ignore this list.
     */
    val removed: List<SnapshotRemoval> = emptyList()
)

/** One deleted book or unsubscribed podcast. [key] is the book's source key or the podcast's feed address. */
@Serializable
data class SnapshotRemoval(val kind: String, val id: String, val key: String = "", val at: Long) {
    companion object {
        const val BOOK = "book"
        const val PODCAST = "podcast"
    }
}

@Serializable
data class SnapshotSettings(
    val skipBackSec: Int = 15,
    val skipForwardSec: Int = 30,
    val smartRewind: Boolean = true,
    val theme: String = "SYSTEM",
    val wifiOnly: Boolean = true,
    val shakeToExtend: Boolean = true,
    val fadeOut: Boolean = true,
    /** Days after which played podcast downloads are removed; 0 is never. */
    val removePlayedAfterDays: Int = 1,
    val booksPerRow: Int = 2,
    val podcastsPerRow: Int = 1,
    /** Background tone, 0–10, of the light and the dark theme. */
    val toneLight: Int = 5,
    val toneDark: Int = 5,
    val automaticAmbience: Boolean = false,
    val nightSleep: Boolean = false,
    val nightStartHour: Int = NightSleep.DEFAULT_START_HOUR,
    val nightEndHour: Int = NightSleep.DEFAULT_END_HOUR,
    val lastSleepChoice: Int = 0
)

@Serializable
data class SnapshotBook(
    val id: String,
    val title: String,
    val author: String,
    val series: String? = null,
    val seriesIndex: Double? = null,
    val durationMs: Long,
    val positionMs: Long,
    val speed: Float,
    val skipSilence: Boolean,
    val voiceBoost: Boolean,
    val mono: Boolean = false,
    val evenVolume: Boolean = false,
    val eqPreset: Int = 0,
    val genre: String? = null,
    /** Null: never chosen; "off"; or an ambience name (ADR 0008). */
    val ambience: String? = null,
    val ambienceVolume: Int = 20,
    val status: String,
    val addedAt: Long,
    val lastPlayedAt: Long? = null,
    val driveFolderId: String? = null,
    val coverDriveId: String? = null,
    val sourceKey: String = "",
    val files: List<SnapshotFile>,
    val chapters: List<SnapshotChapter>,
    val bookmarks: List<SnapshotBookmark> = emptyList()
)

@Serializable
data class SnapshotFile(
    val index: Int,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val md5: String? = null,
    val driveFileId: String? = null
)

@Serializable
data class SnapshotChapter(val index: Int, val title: String, val startMs: Long, val endMs: Long, val fileIndex: Int)

@Serializable
data class SnapshotPodcast(
    val id: String,
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val imageUrl: String? = null,
    val customTitle: String? = null,
    val customAuthor: String? = null,
    val customImageDriveId: String? = null,
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val voiceBoost: Boolean = false,
    val introSkipSec: Int = 0,
    val outroSkipSec: Int = 0,
    val addedAt: Long = 0,
    val oldestFirst: Boolean = false,
    val mono: Boolean = false,
    val evenVolume: Boolean = false,
    val eqPreset: Int = 0,
    val autoDownload: Boolean = false,
    val notifyNew: Boolean = false,
    /** Place on the Podcasts tab, smallest first. 0 for all in files from before the order could be changed. */
    val sortOrder: Int = 0,
    val ambience: String? = null,
    val ambienceVolume: Int = 20,
    /** Favourite episodes, found again by guid or audio address after the feed's first refresh (ADR 0007). */
    val favourites: List<SnapshotFavourite> = emptyList(),
    /** Episodes started, played or bookmarked, found again the same way (ADR 0005). Never their audio. */
    val episodes: List<SnapshotEpisode> = emptyList()
)

/** What the listener did with an episode: enough to find it in the feed again, and to carry on where they were. */
@Serializable
data class SnapshotEpisode(
    val guid: String,
    val audioUrl: String,
    val positionMs: Long = 0,
    val played: Boolean = false,
    val playedAt: Long? = null,
    val bookmarks: List<SnapshotBookmark> = emptyList()
)

/** A favourite episode: enough to find it in the feed again, and when it became one. */
@Serializable
data class SnapshotFavourite(val guid: String, val audioUrl: String, val at: Long)

@Serializable
data class SnapshotBookmark(val positionMs: Long, val note: String, val createdAt: Long)

object LibrarySnapshotJson {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: LibrarySnapshot): String = json.encodeToString(LibrarySnapshot.serializer(), snapshot)

    /**
     * Newest library.json layout this app understands. 2 added what was listened to in podcasts: an app that only
     * knows 1 must not write the file again without it (ADR 0005).
     */
    const val VERSION = 2

    /** Null when the text is broken or was written by a newer app that this one cannot fully understand. */
    fun decode(text: String): LibrarySnapshot? =
        runCatching { json.decodeFromString(LibrarySnapshot.serializer(), text) }.getOrNull()
            ?.takeIf { it.version <= VERSION }

    /** True when [text] is a library.json written by a newer app than this one (its version is higher). */
    fun isNewer(text: String): Boolean = runCatching {
        json.parseToJsonElement(text).jsonObject["version"]?.jsonPrimitive?.intOrNull
    }.getOrNull()?.let { it > VERSION } == true

    /** Only books whose audio is fully in Drive can be restored. */
    fun restorable(snapshot: LibrarySnapshot): List<SnapshotBook> = snapshot.books.filter { b ->
        isSafeId(b.id) && b.files.isNotEmpty() && b.files.all { it.driveFileId != null && it.md5 != null }
    }

    /**
     * Books in library.json that can't be restored (audio not fully in Drive) and this phone doesn't have.
     * They are carried into every later backup instead of being dropped.
     */
    fun carried(
        snapshot: LibrarySnapshot,
        knownIds: Set<String>,
        knownSourceKeys: Set<String> = emptySet()
    ): List<SnapshotBook> {
        val restorable = restorable(snapshot).map { it.id }.toSet()
        return snapshot.books.filter {
            isSafeId(it.id) && it.id !in restorable && !isOnPhone(it, knownIds, knownSourceKeys)
        }
    }

    /**
     * Books in library.json that this phone doesn't have yet and can be restored. A book counts as on the phone by
     * id, or by its audio's source key: the same files imported again on a new install get a new id, and restoring
     * the old copy too would show the book twice.
     */
    fun missing(snapshot: LibrarySnapshot, knownIds: Set<String>, knownSourceKeys: Set<String>): List<SnapshotBook> =
        restorable(snapshot).filter { !isOnPhone(it, knownIds, knownSourceKeys) }

    /**
     * Carried books still worth carrying: once the same book is on the phone (by id, or the same audio imported
     * again under a new id) the old entry goes, and each book is carried once.
     */
    fun stillCarried(
        carried: List<SnapshotBook>,
        knownIds: Set<String>,
        knownSourceKeys: Set<String>
    ): List<SnapshotBook> = carried.filter { !isOnPhone(it, knownIds, knownSourceKeys) }.distinctBy { it.id }

    /**
     * [snapshot] without the books and podcasts its own removal list names. A restore never brings back something
     * that was deleted on purpose, even when an older phone wrote it back into the file.
     */
    fun live(snapshot: LibrarySnapshot): LibrarySnapshot {
        if (snapshot.removed.isEmpty()) return snapshot
        val gone = Removals.Index(snapshot.removed)
        return snapshot.copy(
            books = snapshot.books.filter { !gone.book(it.id, it.sourceKey) },
            podcasts = snapshot.podcasts.filter { !gone.podcast(it.id, it.feedUrl) }
        )
    }

    private fun isOnPhone(b: SnapshotBook, knownIds: Set<String>, knownSourceKeys: Set<String>): Boolean =
        b.id in knownIds || (b.sourceKey.isNotEmpty() && b.sourceKey in knownSourceKeys)

    fun encodeBooks(books: List<SnapshotBook>): String =
        json.encodeToString(ListSerializer(SnapshotBook.serializer()), books)

    fun encodeRemovals(list: List<SnapshotRemoval>): String =
        json.encodeToString(ListSerializer(SnapshotRemoval.serializer()), list)

    fun decodeRemovals(text: String): List<SnapshotRemoval> =
        runCatching {
            json.decodeFromString(ListSerializer(SnapshotRemoval.serializer()), text)
        }.getOrDefault(emptyList())

    fun decodeBooks(text: String): List<SnapshotBook> =
        runCatching { json.decodeFromString(ListSerializer(SnapshotBook.serializer()), text) }.getOrDefault(emptyList())

    /** Ids become folder names on restore, so only plain ones are trusted: never "..", slashes or anything else. */
    fun isSafeId(id: String): Boolean = id.isNotEmpty() && id.length <= MAX_ID_LENGTH && SAFE_ID.matches(id)

    private val SAFE_ID = Regex("[A-Za-z0-9_-]+")
    private const val MAX_ID_LENGTH = 128
}
