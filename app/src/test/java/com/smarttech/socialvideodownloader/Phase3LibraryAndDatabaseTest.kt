package com.smarttech.socialvideodownloader

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.smarttech.socialvideodownloader.data.local.AppDatabase
import com.smarttech.socialvideodownloader.data.local.DownloadEntity
import com.smarttech.socialvideodownloader.data.repository.DownloadRepository
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.LibraryFilter
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.LibrarySort
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.domain.model.MediaType
import com.smarttech.socialvideodownloader.downloader.storage.MediaStorageManager
import com.smarttech.socialvideodownloader.utils.MediaSearchMatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3LibraryAndDatabaseTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var storageManager: MediaStorageManager
    private lateinit var repository: DownloadRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storageManager = MediaStorageManager(context)
        repository = DownloadRepository(database.downloadDao(), storageManager)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `migration 2 to 3 backfills completed and failed tasks while excluding queued`() = runTest {
        val dbName = "mig_2_3_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v2 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v2.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `download_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sanitizedSourceUrl` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `extractor` TEXT NOT NULL,
                `thumbnailUrl` TEXT,
                `durationSeconds` INTEGER,
                `selectedFormatId` TEXT,
                `selectedExt` TEXT,
                `localOutputPath` TEXT,
                `status` TEXT NOT NULL,
                `createdAtEpochMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v2.execSQL(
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
        v2.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_dedupeKey` ON `download_tasks` (`dedupeKey`)")
        v2.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_status_queuePosition` ON `download_tasks` (`status`, `queuePosition`)")
        v2.execSQL(
            """
            INSERT INTO `download_tasks` VALUES
                ('t1','k1','https://a.com','https://a.com','Done Video',NULL,'YouTube',120,'18',NULL,'PROGRESSIVE','mp4','720p','MOVIES','COMPLETED',1,100.0,1000,1000,NULL,NULL,'content://media/external/video/media/1','done.mp4','video/mp4',1000,NULL,NULL,0,100,200,300),
                ('t2','k2','https://b.com','https://b.com','Audio Failed',NULL,'SoundCloud',60,'m4a',NULL,'AUDIO_ONLY','m4a',NULL,'MUSIC','FAILED',2,0.0,0,500,NULL,NULL,NULL,NULL,NULL,NULL,'NETWORK_INTERRUPTED',NULL,1,100,250,NULL),
                ('t3','k3','https://c.com','https://c.com','Still Queued',NULL,'Vimeo',90,'22',NULL,'PROGRESSIVE','mp4','1080p','MOVIES','QUEUED',3,0.0,0,2000,NULL,NULL,NULL,NULL,NULL,NULL,NULL,NULL,0,100,260,NULL)
            """.trimIndent()
        )
        v2.version = 2
        v2.close()

        val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val rows = upgraded.downloadDao().observeAll().first()
            assertEquals(2, rows.size)
            assertTrue(rows.any { it.title == "Done Video" && it.mediaType == "VIDEO" && it.downloadStatus == "COMPLETED" })
            assertTrue(rows.any { it.title == "Audio Failed" && it.mediaType == "AUDIO" && it.downloadStatus == "FAILED" })
            assertFalse(rows.any { it.title == "Still Queued" })
        } finally {
            upgraded.close()
            dbFile.delete()
        }
    }

    @Test
    fun `dao handles insert deduplication, favorites, rename metadata, and history-only clear`() = runTest {
        val dao = database.downloadDao()
        val id1 = dao.insertIfNotDuplicate(
            entity(title = "First Video", dedupeKey = "key1", status = DownloadStatus.COMPLETED, size = 1000L)
        )
        val dupId = dao.insertIfNotDuplicate(
            entity(title = "First Video", dedupeKey = "key1", status = DownloadStatus.COMPLETED, size = 1000L)
        )
        assertEquals(id1, dupId)

        val id2 = dao.insertIfNotDuplicate(
            entity(title = "Failed Item", dedupeKey = "key2", status = DownloadStatus.FAILED, uri = null)
        )

        assertTrue(repository.toggleFavorite(id1))
        assertTrue(dao.getById(id1)!!.isFavorite)
        assertFalse(repository.toggleFavorite(id1))
        assertFalse(dao.getById(id1)!!.isFavorite)

        dao.updateFileMetadata(id1, "Renamed Video", "Renamed Video.mp4", "content://media/1")
        assertEquals("Renamed Video", dao.getById(id1)?.title)

        val cleared = repository.clearCompletedHistoryRecordsOnly()
        assertEquals(1, cleared)
        assertNull(dao.getById(id1))
        assertNotNull(dao.getById(id2))
    }

    @Test
    fun `search matcher normalizes Arabic diacritics and letter variants and supports English`() {
        val arabicItem = mediaItem(
            id = 1,
            title = "شَرْحُ الأَندْرُوِيدِ وَالمَدْرَسَة",
            fileName = "شرح_الاندرويد.mp4",
            platform = "YouTube",
            ext = "mp4"
        )
        val englishItem = mediaItem(
            id = 2,
            title = "Kotlin Coroutines Guide",
            fileName = "kotlin_audio_lesson.m4a",
            platform = "SoundCloud",
            ext = "m4a",
            mediaType = MediaType.AUDIO
        )

        assertTrue(MediaSearchMatcher.matches(arabicItem, "اندرويد"))
        assertTrue(MediaSearchMatcher.matches(arabicItem, "المدرسه"))
        assertTrue(MediaSearchMatcher.matches(englishItem, "COROUTINES"))
        assertTrue(MediaSearchMatcher.matches(englishItem, "soundcloud"))
        assertTrue(MediaSearchMatcher.matches(englishItem, "m4a"))
        assertFalse(MediaSearchMatcher.matches(englishItem, "youtube"))
    }

    @Test
    fun `filters and sort orders work across all six filters and five sorts`() {
        val items = listOf(
            mediaItem(1, "Charlie", size = 300L, date = 100L, type = MediaType.VIDEO, status = DownloadStatus.COMPLETED, fav = true),
            mediaItem(2, "Alpha", size = 100L, date = 300L, type = MediaType.AUDIO, status = DownloadStatus.COMPLETED, fav = false),
            mediaItem(3, "Bravo", size = 500L, date = 200L, type = MediaType.VIDEO, status = DownloadStatus.FAILED, fav = true)
        )

        assertEquals(3, MediaSearchMatcher.filterAndSort(items, LibraryFilter.ALL, LibrarySort.NEWEST, "").size)
        assertEquals(listOf(1L, 3L), MediaSearchMatcher.filterAndSort(items, LibraryFilter.VIDEOS, LibrarySort.OLDEST, "").map { it.id })
        assertEquals(listOf(2L), MediaSearchMatcher.filterAndSort(items, LibraryFilter.AUDIO, LibrarySort.NEWEST, "").map { it.id })
        assertEquals(listOf(2L, 1L), MediaSearchMatcher.filterAndSort(items, LibraryFilter.COMPLETED, LibrarySort.NEWEST, "").map { it.id })
        assertEquals(listOf(3L), MediaSearchMatcher.filterAndSort(items, LibraryFilter.FAILED, LibrarySort.NEWEST, "").map { it.id })
        assertEquals(listOf(3L, 1L), MediaSearchMatcher.filterAndSort(items, LibraryFilter.FAVORITES, LibrarySort.LARGEST, "").map { it.id })
        assertEquals(listOf(2L, 1L, 3L), MediaSearchMatcher.filterAndSort(items, LibraryFilter.ALL, LibrarySort.SMALLEST, "").map { it.id })
        assertEquals(listOf(2L, 3L, 1L), MediaSearchMatcher.filterAndSort(items, LibraryFilter.ALL, LibrarySort.ALPHABETICAL, "").map { it.id })
    }

    @Test
    fun `storage stats exclude missing and failed items and sync detects inaccessible URIs`() = runTest {
        val items = listOf(
            mediaItem(1, "V1", size = 400L, mediaType = MediaType.VIDEO, status = DownloadStatus.COMPLETED, isMissing = false),
            mediaItem(2, "A1", size = 250L, mediaType = MediaType.AUDIO, status = DownloadStatus.COMPLETED, isMissing = false),
            mediaItem(3, "Gone", size = 900L, mediaType = MediaType.VIDEO, status = DownloadStatus.COMPLETED, isMissing = true),
            mediaItem(4, "Fail", size = 700L, mediaType = MediaType.VIDEO, status = DownloadStatus.FAILED, isMissing = false)
        )
        val stats = MediaSearchMatcher.computeStorageStats(items)
        assertEquals(2, stats.totalFiles)
        assertEquals(1, stats.videoCount)
        assertEquals(1, stats.audioCount)
        assertEquals(1, stats.failedCount)
        assertEquals(1, stats.missingCount)
        assertEquals(650L, stats.totalStorageBytes)
        assertEquals(listOf(1L, 2L), stats.largestFiles.map { it.id })

        // Insert a completed DB entry pointing to a non-existent URI and verify sync marks it missing
        val id = database.downloadDao().insert(
            entity(title = "Deleted Externally", uri = "content://nonexistent.provider/media/999", status = DownloadStatus.COMPLETED)
        )
        val summary = repository.syncAndDetectMissingFiles()
        assertEquals(1, summary.checkedCount)
        assertEquals(1, summary.missingCount)
        assertTrue(database.downloadDao().getById(id)!!.isMissing)
    }

    @Test
    fun `decoupled delete and playback compatibility helpers behave safely`() = runTest {
        val idA = database.downloadDao().insert(entity(title = "A", status = DownloadStatus.COMPLETED, uri = "content://fake/1"))
        val idB = database.downloadDao().insert(entity(title = "B", status = DownloadStatus.COMPLETED, uri = "content://fake/2"))

        val batchRecordOnly = repository.deleteMultiple(setOf(idA), deletePhysicalFiles = false)
        assertEquals(1, batchRecordOnly.deletedRecordsCount)
        assertEquals(0, batchRecordOnly.deletedFilesCount)
        assertNull(database.downloadDao().getById(idA))
        assertNotNull(database.downloadDao().getById(idB))

        // Open/Share reject non-content schemes so private paths never leak
        assertNull(storageManager.createOpenIntent("file:///data/user/0/secret.mp4", "video/mp4"))
        assertNull(storageManager.createShareIntent("/data/user/0/secret.mp4", "video/mp4", "Secret"))

        // Playback extension compatibility
        assertTrue(MediaSearchMatcher.isPlaybackSupportedExtension("mp4"))
        assertTrue(MediaSearchMatcher.isPlaybackSupportedExtension(".WEBM"))
        assertTrue(MediaSearchMatcher.isPlaybackSupportedExtension("m4a"))
        assertTrue(MediaSearchMatcher.isPlaybackSupportedExtension("mp3"))
        assertFalse(MediaSearchMatcher.isPlaybackSupportedExtension("flv"))
        assertFalse(MediaSearchMatcher.isPlaybackSupportedExtension(null))
    }

    private fun entity(
        title: String,
        dedupeKey: String? = null,
        status: DownloadStatus = DownloadStatus.COMPLETED,
        uri: String? = "content://media/external/video/media/1",
        size: Long? = 1024L
    ) = DownloadEntity(
        title = title,
        originalUrl = "https://example.com/v",
        thumbnailUrl = null,
        fileName = "$title.mp4",
        filePathOrUri = uri,
        mediaType = MediaType.VIDEO.name,
        fileExtension = "mp4",
        fileSize = size,
        duration = 60L,
        resolution = "720p",
        formatId = "18",
        downloadDate = System.currentTimeMillis(),
        downloadStatus = status.name,
        isFavorite = false,
        platformName = "YouTube",
        dedupeKey = dedupeKey,
        mimeType = "video/mp4",
        destination = MediaDestination.MOVIES.name,
        isMissing = false
    )

    private fun mediaItem(
        id: Long,
        title: String,
        fileName: String = "$title.mp4",
        platform: String = "YouTube",
        ext: String = "mp4",
        size: Long? = 100L,
        date: Long = 1000L,
        type: MediaType = MediaType.VIDEO,
        mediaType: MediaType = type,
        status: DownloadStatus = DownloadStatus.COMPLETED,
        fav: Boolean = false,
        isMissing: Boolean = false
    ) = LibraryMediaItem(
        id = id,
        title = title,
        originalUrl = "https://example.com/$id",
        thumbnailUrl = null,
        fileName = fileName,
        filePathOrUri = "content://media/external/video/media/$id",
        mediaType = mediaType,
        fileExtension = ext,
        fileSize = size,
        duration = 60L,
        resolution = if (mediaType == MediaType.VIDEO) "720p" else null,
        formatId = "18",
        downloadDate = date,
        downloadStatus = status,
        isFavorite = fav,
        platformName = platform,
        mimeType = if (mediaType == MediaType.AUDIO) "audio/mp4" else "video/mp4",
        destination = if (mediaType == MediaType.AUDIO) MediaDestination.MUSIC else MediaDestination.MOVIES,
        isMissing = isMissing
    )
}
