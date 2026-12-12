package no.highres.audiobook.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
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
 * Opens a database exactly as the first released version (1) made it, and lets Room upgrade it with every
 * migration. Room then checks the result against the entities column by column, as it does on the phone, so a
 * migration that does not match its entity fails here instead of stopping the app from opening after an update.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun firstVersionUpgradesToTheCurrentSchemaAndKeepsItsBooks() {
        val name = "migration-test.db"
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
            db.version = 1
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
                assertEquals(emptyList<Podcast>(), room.podcasts().all())
                // Version 6: episode bookmarks and each podcast's episode order work on an upgraded database.
                room.podcasts().insert(Podcast(id = "p1", feedUrl = "https://example.com/feed", title = "Show"))
                assertEquals(false, room.podcasts().get("p1")!!.oldestFirst)
                room.podcasts().setOldestFirst("p1", true)
                assertEquals(true, room.podcasts().get("p1")!!.oldestFirst)
                room.podcasts().insertEpisodes(
                    listOf(
                        Episode(id = "e1", podcastId = "p1", guid = "g", title = "One", publishedAt = 1, audioUrl = "u")
                    )
                )
                room.episodeBookmarks().insert(EpisodeBookmark(episodeId = "e1", positionMs = 42_000))
                assertEquals(42_000L, room.episodeBookmarks().observe("e1").first().single().positionMs)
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
