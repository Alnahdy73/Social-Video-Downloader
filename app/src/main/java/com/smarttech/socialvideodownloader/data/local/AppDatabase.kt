package com.smarttech.socialvideodownloader.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DownloadHistoryEntity::class,
        DownloadTaskEntity::class,
        DownloadEntity::class,
        DiagnosticEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadHistoryDao(): DownloadHistoryDao
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun downloadDao(): DownloadDao
    abstract fun diagnosticDao(): DiagnosticDao

    companion object {
        private const val DB_NAME = "social_video_downloader.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `download_tasks` (
                        `taskId` TEXT NOT NULL,
                        `dedupeKey` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `sanitizedSourceUrl` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `thumbnailUrl` TEXT,
                        `extractor` TEXT NOT NULL,
                        `durationSeconds` INTEGER,
                        `formatId` TEXT NOT NULL,
                        `audioFormatId` TEXT,
                        `formatMode` TEXT NOT NULL,
                        `targetContainer` TEXT NOT NULL,
                        `resolutionLabel` TEXT,
                        `destination` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `queuePosition` INTEGER NOT NULL,
                        `progressPercent` REAL NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL,
                        `totalBytes` INTEGER,
                        `speedBytesPerSec` REAL,
                        `etaSeconds` INTEGER,
                        `outputUri` TEXT,
                        `outputDisplayName` TEXT,
                        `outputMimeType` TEXT,
                        `outputSizeBytes` INTEGER,
                        `errorCode` TEXT,
                        `errorDetail` TEXT,
                        `canResume` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        `completedAtMs` INTEGER,
                        PRIMARY KEY(`taskId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_download_tasks_dedupeKey` ON `download_tasks` (`dedupeKey`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_download_tasks_status_queuePosition` ON `download_tasks` (`status`, `queuePosition`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `originalUrl` TEXT,
                        `thumbnailUrl` TEXT,
                        `fileName` TEXT,
                        `filePathOrUri` TEXT,
                        `mediaType` TEXT NOT NULL,
                        `fileExtension` TEXT NOT NULL,
                        `fileSize` INTEGER,
                        `duration` INTEGER,
                        `resolution` TEXT,
                        `formatId` TEXT,
                        `downloadDate` INTEGER NOT NULL,
                        `downloadStatus` TEXT NOT NULL,
                        `isFavorite` INTEGER NOT NULL,
                        `platformName` TEXT NOT NULL,
                        `dedupeKey` TEXT,
                        `mimeType` TEXT,
                        `destination` TEXT NOT NULL,
                        `isMissing` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_downloadDate` ON `downloads` (`downloadDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_mediaType` ON `downloads` (`mediaType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_isFavorite` ON `downloads` (`isFavorite`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_downloadStatus` ON `downloads` (`downloadStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_dedupeKey` ON `downloads` (`dedupeKey`)")

                // Backfill existing completed/failed Phase 2 tasks safely without duplicating rows
                db.execSQL(
                    """
                    INSERT INTO `downloads` (
                        `title`, `originalUrl`, `thumbnailUrl`, `fileName`, `filePathOrUri`,
                        `mediaType`, `fileExtension`, `fileSize`, `duration`, `resolution`,
                        `formatId`, `downloadDate`, `downloadStatus`, `isFavorite`, `platformName`,
                        `dedupeKey`, `mimeType`, `destination`, `isMissing`
                    )
                    SELECT
                        t.`title`,
                        t.`sanitizedSourceUrl`,
                        t.`thumbnailUrl`,
                        t.`outputDisplayName`,
                        t.`outputUri`,
                        CASE
                            WHEN t.`formatMode` = 'AUDIO_ONLY' OR t.`destination` = 'MUSIC' THEN 'AUDIO'
                            ELSE 'VIDEO'
                        END,
                        LOWER(t.`targetContainer`),
                        COALESCE(t.`outputSizeBytes`, t.`totalBytes`),
                        t.`durationSeconds`,
                        t.`resolutionLabel`,
                        t.`formatId`,
                        COALESCE(t.`completedAtMs`, t.`updatedAtMs`),
                        t.`status`,
                        0,
                        t.`extractor`,
                        t.`dedupeKey`,
                        t.`outputMimeType`,
                        t.`destination`,
                        0
                    FROM `download_tasks` t
                    WHERE t.`status` IN ('COMPLETED', 'FAILED', 'CANCELLED')
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `diagnostic_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `level` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `code` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `sanitizedHost` TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_diagnostic_events_timestampMs` ON `diagnostic_events` (`timestampMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_diagnostic_events_category` ON `diagnostic_events` (`category`)"
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
