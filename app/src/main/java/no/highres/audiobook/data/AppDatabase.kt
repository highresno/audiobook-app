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
        QueueItem::class
    ],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun books(): BookDao

    abstract fun bookmarks(): BookmarkDao

    abstract fun podcasts(): PodcastDao

    abstract fun queue(): QueueDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "audiobook.db")
                .addMigrations(*ALL_MIGRATIONS)
                .build()

        /** Every migration, oldest first. MigrationTest upgrades a version 1 database with these. */
        internal val ALL_MIGRATIONS: Array<Migration> by lazy { arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4) }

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
    }
}
