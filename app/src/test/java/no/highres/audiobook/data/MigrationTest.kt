package no.highres.audiobook.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Opens a database exactly as an older released version (1, 4 or 5) left it, and lets Room upgrade it with the
 * migrations from there. Room then checks the result against the entities column by column, as it does on the phone, so a
 * migration that does not match its entity fails here instead of stopping the app from opening after an update.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun firstVersionUpgradesToTheCurrentSchemaAndKeepsItsBooks() = upgradesFrom(1)

    @Test
    fun versionFourUpgradesToTheCurrentSchemaAndKeepsItsBooksAndPodcasts() = upgradesFrom(4)

    @Test
    fun versionFiveUpgradesToTheCurrentSchemaAndKeepsItsBooksAndPodcasts() = upgradesFrom(5)

    @Test
    fun versionSixUpgradesToTheCurrentSchemaAndKeepsItsBooksAndPodcasts() = upgradesFrom(6)

    @Test
    fun versionSevenUpgradesToTheCurrentSchemaAndKeepsItsBooksAndPodcasts() = upgradesFrom(7)

    @Test
    fun versionEightUpgradesToTheCurrentSchemaAndKeepsItsBooksAndPodcasts() = upgradesFrom(8)

    @Test
    fun versionNineUpgradesToTheCurrentSchemaAndKeepsItsBooksAndPodcasts() = upgradesFrom(9)

    @Test
    fun versionTenUpgradesToTheCurrentSchemaAndKeepsItsBooksAndPodcasts() = upgradesFrom(10)

    /**
     * Builds a database as version [from] left it (version 1 as that release made it, then the real migrations up
     * to [from]), with a book in it and, from version 3, a podcast, and lets Room upgrade the rest of the way.
     */
    private fun upgradesFrom(from: Int) {
        val name = "migration-test-$from.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            V1_SCHEMA.forEach(db::execSQL)
            db.execSQL(
                "INSERT INTO books (id, title, author, series, seriesIndex, coverPath, durationMs, positionMs, " +
                    "speed, skipSilence, voiceBoost, status, storage, driveFolderId, sourceKey, addedAt, " +
                    "lastPlayedAt, pausedAt) VALUES ('b1', 'Old book', 'Author', NULL, NULL, NULL, 3600000, " +
                    "1200000, 1.25, 0, 1, 'IN_PROGRESS', 'LOCAL', NULL, 'key', 1, 2, NULL)"
            )
            db.execSQL(
                "INSERT INTO book_files (bookId, `index`, name, localPath, sizeBytes, durationMs, md5, driveFileId) " +
                    "VALUES ('b1', 0, 'a.mp3', '/x/a.mp3', 10, 3600000, NULL, NULL)"
            )
            db.execSQL("INSERT INTO bookmarks (bookId, positionMs, note, createdAt) VALUES ('b1', 5000, 'Note', 3)")
            val support = db.asSupport()
            AppDatabase.ALL_MIGRATIONS.filter { it.endVersion <= from }.forEach { it.migrate(support) }
            if (from >= 3) {
                db.execSQL(
                    "INSERT INTO podcasts (id, feedUrl, title, author, description, imageUrl, customTitle, " +
                        "customImagePath, customImageDriveId, customImageDrivePath, speed, skipSilence, voiceBoost, " +
                        "introSkipSec, outroSkipSec, addedAt, lastRefreshedAt) VALUES ('p0', " +
                        "'https://example.com/old', 'Old show', 'Host', '', NULL, NULL, NULL, NULL, NULL, 1.0, 0, 0, " +
                        "30, 0, 1, NULL)"
                )
            }
            db.version = from
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val book = room.books().get("b1")
                assertNotNull(book)
                assertEquals("Old book", book!!.title)
                assertEquals(1_200_000L, book.positionMs)
                assertEquals(1, room.books().files("b1").size)
                assertEquals("Note", room.bookmarks().observe("b1").first().single().note)
                if (from >= 3) {
                    val old = room.podcasts().get("p0")
                    assertNotNull(old)
                    assertEquals("Old show", old!!.title)
                    assertEquals(30, old.introSkipSec)
                    assertEquals(false, old.oldestFirst)
                    assertEquals("Host", old.shownAuthor)
                } else {
                    assertEquals(emptyList<Podcast>(), room.podcasts().all())
                }
                // Version 6: episode bookmarks and each podcast's episode order work on an upgraded database.
                room.podcasts().insert(Podcast(id = "p1", feedUrl = "https://example.com/feed", title = "Show"))
                assertEquals(false, room.podcasts().get("p1")!!.oldestFirst)
                room.podcasts().setOldestFirst("p1", true)
                assertEquals(true, room.podcasts().get("p1")!!.oldestFirst)
                // Version 7: the listener's own publisher name.
                room.podcasts().setCustomAuthor("p1", "My publisher")
                assertEquals("My publisher", room.podcasts().get("p1")!!.shownAuthor)
                room.podcasts().insertEpisodes(
                    listOf(
                        Episode(id = "e1", podcastId = "p1", guid = "g", title = "One", publishedAt = 1, audioUrl = "u")
                    )
                )
                room.episodeBookmarks().insert(EpisodeBookmark(episodeId = "e1", positionMs = 42_000))
                assertEquals(42_000L, room.episodeBookmarks().observe("e1").first().single().positionMs)
                // Version 9: favourite episodes, and the listener's own order of the Podcasts tab.
                room.podcasts().setFavourite("e1", 7L)
                assertEquals(7L, room.podcasts().episode("e1")!!.favouritedAt)
                assertEquals("Show", room.podcasts().observeFavourites().first().single().podcastTitle)
                assertEquals(emptyList<String>(), room.podcasts().untouchedEpisodeIds("p1"))
                room.podcasts().setOrder(listOf("p1", "p0"))
                assertEquals(0, room.podcasts().get("p1")!!.sortOrder)
                // Version 10: ambience, and a book's genre and loudness. Old rows start with none chosen at 20 %.
                val upgraded = room.books().get("b1")!!
                assertEquals(null, upgraded.ambience)
                assertEquals(20, upgraded.ambienceVolume)
                assertEquals(listOf("b1"), room.books().withoutGenre().map { it.id })
                room.books().setAmbience("b1", "rain", 35)
                room.books().setGenre("b1", "Fantasy")
                room.books().setLoudness("b1", -18.5f)
                val set = room.books().get("b1")!!
                assertEquals("rain", set.ambience)
                assertEquals(35, set.ambienceVolume)
                assertEquals("Fantasy", set.genre)
                assertEquals(-18.5f, set.loudnessDb!!, 0.001f)
                room.podcasts().setAmbience("p1", "wind", 10)
                assertEquals("wind", room.podcasts().get("p1")!!.ambience)
                // Version 11: who asked for a download, what an episode is about, and the last sign of being awake.
                room.podcasts().queueDownload("e1", automatic = true)
                assertEquals(true, room.podcasts().episode("e1")!!.autoDownloaded)
                room.podcasts().updateEpisodeDescription("e1", "About rain")
                assertEquals("About rain", room.podcasts().episode("e1")!!.description)
                room.sessions().insert(
                    ListenSession(
                        itemId = "b1",
                        startedAt = 1,
                        endedAt = 2,
                        fromMs = 0,
                        toMs = 1,
                        endReason = SessionEnd.SLEEP_TIMER,
                        awakeMs = 1
                    )
                )
                assertEquals(1L, room.sessions().observeRows(0).first().first { it.awakeMs != null }.awakeMs)
            }
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun freshInstallOpens() {
        val room = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            runBlocking { assertEquals(emptyList<Podcast>(), room.podcasts().all()) }
        } finally {
            room.close()
        }
    }

    /** Room's migrations only run plain SQL, so the raw database stands in for Room's wrapper. */
    private fun SQLiteDatabase.asSupport(): SupportSQLiteDatabase = Proxy.newProxyInstance(
        SupportSQLiteDatabase::class.java.classLoader,
        arrayOf(SupportSQLiteDatabase::class.java)
    ) { _, method, args ->
        check(method.name == "execSQL" && args?.size == 1) { "Migrations only need execSQL, not ${method.name}" }
        execSQL(args!![0] as String)
        null
    } as SupportSQLiteDatabase

    private companion object {
        /** What Room created for version 1 (books, files, chapters, bookmarks), from the entities of that release. */
        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `books` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `author` TEXT NOT NULL, " +
                "`series` TEXT, `seriesIndex` REAL, `coverPath` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`positionMs` INTEGER NOT NULL, `speed` REAL NOT NULL, `skipSilence` INTEGER NOT NULL, " +
                "`voiceBoost` INTEGER NOT NULL, `status` TEXT NOT NULL, `storage` TEXT NOT NULL, " +
                "`driveFolderId` TEXT, `sourceKey` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, " +
                "`lastPlayedAt` INTEGER, `pausedAt` INTEGER, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `book_files` (`bookId` TEXT NOT NULL, `index` INTEGER NOT NULL, " +
                "`name` TEXT NOT NULL, `localPath` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, " +
                "`durationMs` INTEGER NOT NULL, `md5` TEXT, `driveFileId` TEXT, PRIMARY KEY(`bookId`, `index`), " +
                "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_book_files_bookId` ON `book_files` (`bookId`)",
            "CREATE TABLE IF NOT EXISTS `chapters` (`bookId` TEXT NOT NULL, `index` INTEGER NOT NULL, " +
                "`title` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `endMs` INTEGER NOT NULL, " +
                "`fileIndex` INTEGER NOT NULL, PRIMARY KEY(`bookId`, `index`), FOREIGN KEY(`bookId`) " +
                "REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_chapters_bookId` ON `chapters` (`bookId`)",
            "CREATE TABLE IF NOT EXISTS `bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`bookId` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `note` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId` ON `bookmarks` (`bookId`)"
        )
    }
}
