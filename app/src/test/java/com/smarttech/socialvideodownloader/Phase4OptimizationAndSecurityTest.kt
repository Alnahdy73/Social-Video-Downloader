package com.smarttech.socialvideodownloader

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.smarttech.socialvideodownloader.data.local.AppDatabase
import com.smarttech.socialvideodownloader.data.local.DiagnosticDao
import com.smarttech.socialvideodownloader.data.local.DownloadTaskEntity
import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.downloader.engine.DownloadJsonParser
import com.smarttech.socialvideodownloader.downloader.engine.PythonDownloadOutcome
import com.smarttech.socialvideodownloader.downloader.engine.RetryPolicy
import com.smarttech.socialvideodownloader.downloader.ffmpeg.FFmpegStreamMuxer
import com.smarttech.socialvideodownloader.downloader.storage.MediaStorageManager
import com.smarttech.socialvideodownloader.python.ExtractionJsonParser
import com.smarttech.socialvideodownloader.utils.DiagnosticCategory
import com.smarttech.socialvideodownloader.utils.DiagnosticLevel
import com.smarttech.socialvideodownloader.utils.DiagnosticLogger
import com.smarttech.socialvideodownloader.utils.ExtractionCache
import com.smarttech.socialvideodownloader.utils.UrlValidationError
import com.smarttech.socialvideodownloader.utils.UrlValidationResult
import com.smarttech.socialvideodownloader.utils.UrlValidator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4OptimizationAndSecurityTest {

    private fun sampleVideoInfo(title: String = "Test Video") = VideoInfo(
        title = title,
        thumbnailUrl = "https://example.com/thumb.jpg",
        durationSeconds = 120L,
        uploader = "Creator",
        extractor = "Example",
        formats = listOf(
            VideoFormat(
                formatId = "22",
                ext = "mp4",
                height = 720,
                width = 1280,
                vcodec = "avc1",
                acodec = "mp4a"
            )
        )
    )

    @Test
    fun `extraction cache returns fresh entry, evicts LRU, expires TTL, and clears`() {
        var nowMs = 1_000L
        val cache = ExtractionCache(maxEntries = 2, ttlMs = 5_000L, clockMs = { nowMs })

        cache.put("https://example.com/v1", sampleVideoInfo("One"))
        cache.put("https://example.com/v2", sampleVideoInfo("Two"))
        // Touch v1 so v2 becomes least recently used
        assertEquals("One", cache.get("https://example.com/v1")?.title)

        // Adding v3 should evict v2
        cache.put("https://example.com/v3", sampleVideoInfo("Three"))
        assertNull(cache.get("https://example.com/v2"))
        assertEquals("One", cache.get("https://example.com/v1")?.title)
        assertEquals("Three", cache.get("https://example.com/v3")?.title)

        // Advance past TTL -> expired entries return null
        nowMs += 6_000L
        assertNull(cache.get("https://example.com/v1"))
        assertNull(cache.get("https://example.com/v3"))

        cache.put("https://example.com/v4", sampleVideoInfo("Four"))
        assertEquals(1, cache.size())
        cache.clear()
        assertEquals(0, cache.size())
    }

    @Test
    fun `retry policy retries transient errors with bounded backoff and rejects permanent errors`() {
        val policy = RetryPolicy(
            maxRetries = 3,
            baseDelayMs = 1_000L,
            maxDelayMs = 10_000L,
            jitterFraction = 0.0
        )

        assertTrue(policy.shouldRetry(DownloadErrorCode.NETWORK_INTERRUPTED, 0))
        assertTrue(policy.shouldRetry(DownloadErrorCode.SERVER_UNAVAILABLE, 1))
        assertTrue(policy.shouldRetry(DownloadErrorCode.RATE_LIMITED, 2))
        assertFalse(policy.shouldRetry(DownloadErrorCode.RATE_LIMITED, 3))

        // Permanent errors must never be retried automatically
        assertFalse(policy.shouldRetry(DownloadErrorCode.INVALID_URL, 0))
        assertFalse(policy.shouldRetry(DownloadErrorCode.EXPIRED_OR_FORBIDDEN_URL, 0))
        assertFalse(policy.shouldRetry(DownloadErrorCode.VIDEO_UNAVAILABLE, 0))
        assertFalse(policy.shouldRetry(DownloadErrorCode.INSUFFICIENT_STORAGE, 0))
        assertFalse(policy.shouldRetry(DownloadErrorCode.CANCELLED, 0))
        assertFalse(policy.shouldRetry(DownloadErrorCode.FFMPEG_UNAVAILABLE, 0))

        // Exponential backoff + RATE_LIMITED 2x multiplier + maxDelay cap
        assertEquals(1_000L, policy.computeDelayMs(DownloadErrorCode.NETWORK_INTERRUPTED, 0))
        assertEquals(2_000L, policy.computeDelayMs(DownloadErrorCode.NETWORK_INTERRUPTED, 1))
        assertEquals(4_000L, policy.computeDelayMs(DownloadErrorCode.NETWORK_INTERRUPTED, 2))
        assertEquals(2_000L, policy.computeDelayMs(DownloadErrorCode.RATE_LIMITED, 0))
        assertEquals(4_000L, policy.computeDelayMs(DownloadErrorCode.RATE_LIMITED, 1))
        assertEquals(10_000L, policy.computeDelayMs(DownloadErrorCode.RATE_LIMITED, 5))
    }

    @Test
    fun `retry policy jitter stays within safe bounds`() {
        val lowPolicy = RetryPolicy(baseDelayMs = 2_000L, maxDelayMs = 10_000L, jitterFraction = 0.2, randomDouble = { 0.0 })
        val highPolicy = RetryPolicy(baseDelayMs = 2_000L, maxDelayMs = 10_000L, jitterFraction = 0.2, randomDouble = { 1.0 })

        assertEquals(1_600L, lowPolicy.computeDelayMs(DownloadErrorCode.SERVER_UNAVAILABLE, 0))
        assertEquals(2_400L, highPolicy.computeDelayMs(DownloadErrorCode.SERVER_UNAVAILABLE, 0))
    }

    @Test
    fun `url validator blocks userInfo, trailing-dot localhost, and ipv4-mapped ipv6 loopback`() {
        val blockedCases = listOf(
            "https://user:pass@example.com/watch?v=1",
            "https://token@example.com/video",
            "http://localhost./watch",
            "https://sub.localhost/video",
            "http://[::ffff:127.0.0.1]/secret",
            "http://[::ffff:192.168.1.10]/admin",
            "http://100.64.0.1/internal",
            "http://[fc00::1]/internal"
        )
        blockedCases.forEach { raw ->
            val result = UrlValidator.validate(raw)
            assertTrue("Expected blocked URL: $raw but got $result", result is UrlValidationResult.Invalid)
        }

        val valid = UrlValidator.validate("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(valid is UrlValidationResult.Valid)

        val invalidScheme = UrlValidator.validate("file:///data/data/com.example/db")
        assertTrue(
            invalidScheme is UrlValidationResult.Invalid &&
                invalidScheme.reason == UrlValidationError.INVALID_SCHEME
        )
    }

    @Test
    fun `json parsers map RATE_LIMITED for extraction and download responses`() {
        val extJson = """{"success":false,"error_code":"RATE_LIMITED","error":"Too many requests","retryable":true}"""
        val extResult = ExtractionJsonParser.parseExtractionResponse(extJson)
        assertTrue(extResult is com.smarttech.socialvideodownloader.domain.model.ExtractionResult.Error)
        val extError = extResult as com.smarttech.socialvideodownloader.domain.model.ExtractionResult.Error
        assertEquals(ExtractionErrorCode.RATE_LIMITED, extError.code)
        assertTrue(extError.retryable)

        val dlJson = """{"success":false,"status":"FAILED","error_code":"RATE_LIMITED","error":"429","can_resume":true}"""
        val dlResult = DownloadJsonParser.parseOutcome(dlJson)
        assertTrue(dlResult is PythonDownloadOutcome.Failed)
        val dlError = dlResult as PythonDownloadOutcome.Failed
        assertEquals(DownloadErrorCode.RATE_LIMITED, dlError.code)
        assertTrue(dlError.canResume)
    }

    @Test
    fun `diagnostic logger redacts cookies, tokens, auth headers, and query parameters`() {
        val raw = "Failed Authorization: Bearer eyJhbGciOiJIUzI1NiJ9 Cookie: sid=abc123 " +
            "https://cdn.example.com/video.mp4?sig=secret&token=xyz&expires=999"
        val redacted = DiagnosticLogger.redactSensitiveText(raw)

        assertFalse("Secret token leaked: $redacted", redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse("Cookie leaked: $redacted", redacted.contains("sid=abc123"))
        assertFalse("Signed query leaked: $redacted", redacted.contains("sig=secret"))
        assertFalse("Query token leaked: $redacted", redacted.contains("token=xyz"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun `media storage manager inspects partial files and blocks path traversal`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = MediaStorageManager(context)
        val taskId = "phase4_test_task_${System.nanoTime()}"

        val emptyStatus = storage.inspectTaskTempDir(taskId)
        assertEquals(0L, emptyStatus.totalBytes)
        assertFalse(emptyStatus.hasPartialFiles)

        val taskDir = storage.getTaskTempDir(taskId)
        val partFile = File(taskDir, "stream_single.mp4.part")
        partFile.writeBytes(ByteArray(4096))

        val partialStatus = storage.inspectTaskTempDir(taskId)
        assertEquals(4096L, partialStatus.totalBytes)
        assertTrue(partialStatus.hasPartialFiles)

        // Traversal characters are sanitized and stay strictly inside tempRootDir
        val traversalDir = storage.getTaskTempDir("../../outside")
        assertTrue(
            traversalDir.canonicalPath.startsWith(storage.tempRootDir.canonicalPath + File.separator)
        )

        storage.deleteTaskTempDir(taskId)
        assertFalse(taskDir.exists())
    }

    @Test
    fun `ffmpeg mux args preserve stream copy and add faststart for mp4`() {
        val copyArgs = FFmpegStreamMuxer.buildMuxArgs(
            videoPath = "/tmp/v.mp4",
            audioPath = "/tmp/a.m4a",
            outputPath = "/tmp/out.mp4",
            containerExt = "mp4",
            transcodeAudioToAac = false
        ).toList()
        assertTrue(copyArgs.contains("-c"))
        assertTrue(copyArgs.contains("copy"))
        assertTrue(copyArgs.contains("+faststart"))

        val fallbackArgs = FFmpegStreamMuxer.buildMuxArgs(
            videoPath = "/tmp/v.webm",
            audioPath = "/tmp/a.opus",
            outputPath = "/tmp/out.mp4",
            containerExt = "mp4",
            transcodeAudioToAac = true
        ).toList()
        assertTrue(fallbackArgs.contains("aac"))
        assertTrue(fallbackArgs.contains("192k"))
    }

    @Test
    fun `migration 3 to 4 creates diagnostic_events and caps retained rows at 200`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_3_4_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a real v3 SQLite fixture matching Room v3 schema
        val v3Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v3Db.execSQL(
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
        v3Db.execSQL(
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
        v3Db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_dedupeKey` ON `download_tasks` (`dedupeKey`)")
        v3Db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_status_queuePosition` ON `download_tasks` (`status`, `queuePosition`)")
        v3Db.execSQL(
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
        v3Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_downloadDate` ON `downloads` (`downloadDate`)")
        v3Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_mediaType` ON `downloads` (`mediaType`)")
        v3Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_isFavorite` ON `downloads` (`isFavorite`)")
        v3Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_downloadStatus` ON `downloads` (`downloadStatus`)")
        v3Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_dedupeKey` ON `downloads` (`dedupeKey`)")
        v3Db.version = 3
        v3Db.close()

        val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val logger = DiagnosticLogger(upgraded.diagnosticDao())
            repeat(210) { idx ->
                logger.logNow(
                    level = DiagnosticLevel.INFO,
                    category = DiagnosticCategory.DOWNLOAD,
                    code = "EVT_$idx",
                    message = "Test message $idx?token=secret$idx",
                    rawUrl = "https://example.com/v/$idx?sig=hidden"
                )
            }
            assertEquals(DiagnosticDao.MAX_RETAINED_EVENTS, upgraded.diagnosticDao().count())

            val recent = logger.getRecent(5)
            assertEquals(5, recent.size)
            assertFalse(recent.first().message.contains("secret"))
            assertEquals("https://example.com", recent.first().sanitizedHost)

            val report = logger.formatShareableReport(recent, "1.0.0", 36, "arm64-v8a")
            assertTrue(report.contains("Local Diagnostic Report"))
            assertTrue(report.contains("arm64-v8a"))
        } finally {
            upgraded.close()
            dbFile.delete()
        }
    }

    @Test
    fun `recovery updates verified partial bytes and clears resume when source url missing`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val storage = MediaStorageManager(context)

        try {
            val now = 10_000L
            val taskWithPart = DownloadTaskEntity(
                taskId = "recover_with_part",
                dedupeKey = "k1",
                sourceUrl = "https://example.com/watch?v=1",
                sanitizedSourceUrl = "https://example.com",
                title = "Partial Video",
                thumbnailUrl = null,
                extractor = "Example",
                durationSeconds = 60L,
                formatId = "18",
                audioFormatId = null,
                formatMode = "PROGRESSIVE",
                targetContainer = "mp4",
                resolutionLabel = "360p",
                destination = "MOVIES",
                status = DownloadStatus.DOWNLOADING.name,
                queuePosition = 1,
                progressPercent = 10f,
                downloadedBytes = 100L,
                totalBytes = 10_000L,
                speedBytesPerSec = 500.0,
                etaSeconds = 20L,
                outputUri = null,
                outputDisplayName = null,
                outputMimeType = null,
                outputSizeBytes = null,
                errorCode = null,
                errorDetail = null,
                canResume = true,
                createdAtMs = now,
                updatedAtMs = now,
                completedAtMs = null
            )
            val taskNoUrl = taskWithPart.copy(
                taskId = "recover_no_url",
                dedupeKey = "k2",
                sourceUrl = "",
                title = "No URL Video"
            )
            db.downloadTaskDao().upsert(taskWithPart)
            db.downloadTaskDao().upsert(taskNoUrl)

            val dir = storage.getTaskTempDir("recover_with_part")
            File(dir, "stream_single.mp4.part").writeBytes(ByteArray(2_500))

            // Mirror repository recovery verification logic
            val active = db.downloadTaskDao().getActiveTasks()
            assertEquals(2, active.size)
            active.forEach { entity ->
                val partials = storage.inspectTaskTempDir(entity.taskId)
                val pct = if (entity.totalBytes != null && entity.totalBytes > 0L && partials.totalBytes > 0L) {
                    ((partials.totalBytes.toFloat() / entity.totalBytes.toFloat()) * 100f).coerceIn(0f, 99f)
                } else 0f
                val canResume = entity.sourceUrl.isNotBlank() &&
                    (partials.hasPartialFiles || entity.errorCode != DownloadErrorCode.EXPIRED_OR_FORBIDDEN_URL.name)
                db.downloadTaskDao().updateRecoveredTaskState(
                    taskId = entity.taskId,
                    downloadedBytes = partials.totalBytes,
                    progressPercent = pct,
                    errorCode = DownloadErrorCode.PROCESS_INTERRUPTED.name,
                    errorDetail = "Recovered",
                    canResume = canResume,
                    nowMs = now + 500L
                )
            }

            val updatedPart = db.downloadTaskDao().getById("recover_with_part")
            assertNotNull(updatedPart)
            assertEquals(DownloadStatus.PAUSED.name, updatedPart!!.status)
            assertEquals(2_500L, updatedPart.downloadedBytes)
            assertEquals(25f, updatedPart.progressPercent, 0.1f)
            assertTrue(updatedPart.canResume)

            val updatedNoUrl = db.downloadTaskDao().getById("recover_no_url")
            assertNotNull(updatedNoUrl)
            assertEquals(DownloadStatus.PAUSED.name, updatedNoUrl!!.status)
            assertEquals(0L, updatedNoUrl.downloadedBytes)
            assertFalse(updatedNoUrl.canResume)

            storage.deleteTaskTempDir("recover_with_part")
        } finally {
            db.close()
        }
    }
}
