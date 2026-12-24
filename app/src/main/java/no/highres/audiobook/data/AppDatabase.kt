package no.highres.audiobook.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Book::class,
        BookFile::class,
        Chapter::class,
        Bookmark::class,
        Podcast::class,
        Episode::class,
        QueueItem::class,
        ListenSession::class,
        EpisodeBookmark::class
    ],
    version = 11,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun books(): BookDao

    abstract fun bookmarks(): BookmarkDao

    abstract fun episodeBookmarks(): EpisodeBookmarkDao

    abstract fun podcasts(): PodcastDao

    abstract fun queue(): QueueDao

    abstract fun sessions(): ListenSessionDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "audiobook.db")
                .addMigrations(*ALL_MIGRATIONS)
                .build()

        /** Every migration, oldest first. MigrationTest upgrades a version 1 database with these. */
        internal val ALL_MIGRATIONS: Array<Migration> by lazy {
            arrayOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11
            )
        }

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN coverDriveId TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN coverDrivePath TEXT")
                db.execSQL("ALTER TABLE book_files ADD COLUMN uploadSessionUri TEXT")
            }
        }

        /** Step 3: podcasts and their episodes. Must match the entities exactly, or Room refuses to open. */
        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `podcasts` (`id` TEXT NOT NULL, `feedUrl` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `author` TEXT NOT NULL, `description` TEXT NOT NULL, " +
                        "`imageUrl` TEXT, " +
                        "`customTitle` TEXT, `customImagePath` TEXT, `customImageDriveId` TEXT, " +
                        "`customImageDrivePath` TEXT, `speed` REAL NOT NULL, `skipSilence` INTEGER NOT NULL, " +
                        "`voiceBoost` INTEGER NOT NULL, `introSkipSec` INTEGER NOT NULL, " +
                        "`outroSkipSec` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `lastRefreshedAt` INTEGER, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `episodes` (`id` TEXT NOT NULL, `podcastId` TEXT NOT NULL, " +
                        "`guid` TEXT NOT NULL, `title` TEXT NOT NULL, `publishedAt` INTEGER NOT NULL, " +
                        "`audioUrl` TEXT NOT NULL, `mimeType` TEXT, `sizeBytes` INTEGER NOT NULL, " +
                        "`durationMs` INTEGER NOT NULL, `imageUrl` TEXT, `positionMs` INTEGER NOT NULL, " +
                        "`played` INTEGER NOT NULL, `isNew` INTEGER NOT NULL, `lastPlayedAt` INTEGER, " +
                        "`pausedAt` INTEGER, `download` TEXT NOT NULL, `localPath` TEXT, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`podcastId`) REFERENCES `podcasts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_episodes_podcastId` ON `episodes` (`podcastId`)")
            }
        }

        /** Step 4: Up next. Must match [QueueItem] exactly, or Room refuses to open. */
        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `queue_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`itemId` TEXT NOT NULL, `position` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_queue_items_itemId` ON `queue_items` (`itemId`)")
            }
        }

        /** Step 4: listening history and stats. Must match [ListenSession] exactly, or Room refuses to open. */
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `listen_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`itemId` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER NOT NULL, " +
                        "`fromMs` INTEGER NOT NULL, `toMs` INTEGER NOT NULL, `endReason` TEXT NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listen_sessions_itemId` ON `listen_sessions` (`itemId`)")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_listen_sessions_startedAt` ON `listen_sessions` (`startedAt`)"
                )
            }
        }

        /**
         * Bookmarks in episodes, and each podcast's episode order. Must match [EpisodeBookmark] and [Podcast]
         * exactly, or Room refuses to open.
         */
        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `episode_bookmarks` " +
                        "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `episodeId` TEXT NOT NULL, " +
                        "`positionMs` INTEGER NOT NULL, `note` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, FOREIGN KEY(`episodeId`) REFERENCES `episodes`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_episode_bookmarks_episodeId` ON `episode_bookmarks` (`episodeId`)"
                )
                db.execSQL("ALTER TABLE podcasts ADD COLUMN `oldestFirst` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** The listener's own publisher name for a podcast. Must match [Podcast] exactly, or Room refuses to open. */
        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE podcasts ADD COLUMN `customAuthor` TEXT")
            }
        }

        /**
         * Sound choices for books and podcasts, automatic downloads and new-episode alerts per podcast, and the
         * feed's chapters and transcript links per episode (ADR 0006). Must match the entities exactly.
         */
        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("books", "podcasts").forEach { table ->
                    db.execSQL("ALTER TABLE $table ADD COLUMN `mono` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE $table ADD COLUMN `evenVolume` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE $table ADD COLUMN `eqPreset` INTEGER NOT NULL DEFAULT 0")
                }
                db.execSQL("ALTER TABLE podcasts ADD COLUMN `autoDownload` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE podcasts ADD COLUMN `notifyNew` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE episodes ADD COLUMN `chaptersUrl` TEXT")
                db.execSQL("ALTER TABLE episodes ADD COLUMN `transcriptUrl` TEXT")
                db.execSQL("ALTER TABLE episodes ADD COLUMN `transcriptType` TEXT")
            }
        }

        /**
         * Favourite episodes, and the listener's own order of the Podcasts tab. The order starts as the A to Z order
         * the tab showed before, so nothing moves on the update.
         */
        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN `favouritedAt` INTEGER")
                db.execSQL("ALTER TABLE podcasts ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE podcasts SET sortOrder = (SELECT COUNT(*) FROM podcasts o WHERE " +
                        "COALESCE(o.customTitle, o.title) COLLATE NOCASE < " +
                        "COALESCE(podcasts.customTitle, podcasts.title) COLLATE NOCASE " +
                        "OR (COALESCE(o.customTitle, o.title) COLLATE NOCASE = " +
                        "COALESCE(podcasts.customTitle, podcasts.title) COLLATE NOCASE AND o.id < podcasts.id))"
                )
            }
        }

        /** Ambience per book and podcast, and each book's genre and measured loudness (ADR 0008). */
        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("books", "podcasts").forEach { table ->
                    db.execSQL("ALTER TABLE $table ADD COLUMN `ambience` TEXT")
                    db.execSQL("ALTER TABLE $table ADD COLUMN `ambienceVolume` INTEGER NOT NULL DEFAULT 20")
                }
                db.execSQL("ALTER TABLE books ADD COLUMN `genre` TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN `loudnessDb` REAL")
            }
        }

        /**
         * Which downloads the app made by itself and which it must not make again, an episode's description, and
         * where the sleep timer was set in a listening session (ADR 0009).
         */
        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN `autoDownloaded` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE episodes ADD COLUMN `downloadDeclined` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE episodes ADD COLUMN `description` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE listen_sessions ADD COLUMN `awakeMs` INTEGER")
            }
        }
    }
}
