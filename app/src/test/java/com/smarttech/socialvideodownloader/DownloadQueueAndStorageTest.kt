package com.smarttech.socialvideodownloader

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.smarttech.socialvideodownloader.data.local.AppDatabase
import com.smarttech.socialvideodownloader.data.local.DownloadTaskEntity
import com.smarttech.socialvideodownloader.downloader.storage.MediaStorageManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadQueueAndStorageTest {

    private lateinit var db: AppDatabase
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleEntity(
        taskId: String,
        dedupeKey: String,
        status: String = "QUEUED",
        queuePosition: Int = 1
    ) = DownloadTaskEntity(
        taskId = taskId,
        dedupeKey = dedupeKey,
        sourceUrl = "https://example.com/watch?v=$taskId",
        sanitizedSourceUrl = "https://example.com",
        title = "Video $taskId",
        thumbnailUrl = null,
        extractor = "Example",
        durationSeconds = 120L,
        formatId = "22",
        audioFormatId = null,
        formatMode = "PROGRESSIVE",
        targetContainer = "mp4",
        resolutionLabel = "720p",
        destination = "MOVIES",
        status = status,
        queuePosition = queuePosition,
        progressPercent = 0f,
        downloadedBytes = 0L,
        totalBytes = 10_000L,
        speedBytesPerSec = null,
        etaSeconds = null,
        outputUri = null,
        outputDisplayName = null,
        outputMimeType = null,
        outputSizeBytes = null,
        errorCode = null,
        errorDetail = null,
        canResume = true,
        createdAtMs = queuePosition.toLong(),
        updatedAtMs = queuePosition.toLong(),
        completedAtMs = null
    )

    @Test
    fun `queue ordering, duplicate prevention, interruption recovery, and completion privacy clearing`() = runTest {
        val dao = db.downloadTaskDao()
        dao.upsert(sampleEntity("t2", "dup2", queuePosition = 2))
        dao.upsert(sampleEntity("t1", "dup1", queuePosition = 1))

        val ordered = dao.getQueuedTasksOrdered()
        assertEquals(listOf("t1", "t2"), ordered.map { it.taskId })
        assertEquals(1, dao.countActiveDuplicate("dup1"))
        assertEquals(0, dao.countActiveDuplicate("dup_missing"))

        // Simulate active transfer interrupted by OS process death
        dao.updateProgress("t1", "DOWNLOADING", 45f, 4500L, 10000L, 1000.0, 5L, 10L)
        val recovered = dao.markActiveTasksInterruptedAsPaused(20L)
        assertEquals(1, recovered)
        val pausedTask = dao.getById("t1")!!
        assertEquals("PAUSED", pausedTask.status)
        assertEquals("PROCESS_INTERRUPTED", pausedTask.errorCode)
        assertTrue(pausedTask.canResume)

        // Resume -> requeue
        dao.requeueTask("t1", 3, 25L)
        assertEquals("QUEUED", dao.getById("t1")!!.status)

        // Complete -> clears raw sourceUrl for privacy
        dao.markCompleted("t1", "content://media/external/video/media/9", "Video t1_720p.mp4", "video/mp4", 10_000L, 30L)
        val completed = dao.getById("t1")!!
        assertEquals("COMPLETED", completed.status)
        assertEquals("", completed.sourceUrl)
        assertEquals(100f, completed.progressPercent, 0.01f)
        assertEquals(0, dao.countActiveDuplicate("dup1"))

        val all = dao.observeAllTasks().first()
        assertEquals(2, all.size)
    }

    @Test
    fun `temp directory lifecycle and orphan cleanup work cleanly`() {
        val storage = MediaStorageManager(context)
        val activeDir = storage.getTaskTempDir("active-task")
        val staleDir = storage.getTaskTempDir("stale-task")
        File(staleDir, "partial.part").writeBytes(ByteArray(32))
        staleDir.setLastModified(System.currentTimeMillis() - 48L * 60L * 60L * 1000L)

        val removed = storage.cleanupOrphanTempDirs(activeTaskIds = setOf("active-task"))
        assertEquals(1, removed)
        assertTrue(activeDir.exists())
        assertFalse(staleDir.exists())

        storage.deleteTaskTempDir("active-task")
        assertFalse(activeDir.exists())
    }
}
