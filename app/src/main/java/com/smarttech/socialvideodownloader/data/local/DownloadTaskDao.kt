package com.smarttech.socialvideodownloader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {

    @Query("SELECT * FROM download_tasks ORDER BY createdAtMs DESC")
    fun observeAllTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getById(taskId: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE status = 'QUEUED' ORDER BY queuePosition ASC, createdAtMs ASC")
    suspend fun getQueuedTasksOrdered(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE status IN ('PREPARING', 'DOWNLOADING', 'MERGING')")
    suspend fun getActiveTasks(): List<DownloadTaskEntity>

    @Query("SELECT COUNT(*) FROM download_tasks WHERE status IN ('PREPARING', 'DOWNLOADING', 'MERGING')")
    suspend fun countActiveTasks(): Int

    @Query("SELECT COALESCE(MAX(queuePosition), 0) FROM download_tasks WHERE status = 'QUEUED'")
    suspend fun getMaxQueuePosition(): Int

    @Query(
        "SELECT COUNT(*) FROM download_tasks " +
            "WHERE dedupeKey = :dedupeKey " +
            "AND status IN ('QUEUED', 'PREPARING', 'DOWNLOADING', 'MERGING', 'PAUSED')"
    )
    suspend fun countActiveDuplicate(dedupeKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadTaskEntity)

    @Query(
        "UPDATE download_tasks SET " +
            "status = :status, " +
            "progressPercent = :progressPercent, " +
            "downloadedBytes = :downloadedBytes, " +
            "totalBytes = :totalBytes, " +
            "speedBytesPerSec = :speedBytesPerSec, " +
            "etaSeconds = :etaSeconds, " +
            "updatedAtMs = :updatedAtMs " +
            "WHERE taskId = :taskId"
    )
    suspend fun updateProgress(
        taskId: String,
        status: String,
        progressPercent: Float,
        downloadedBytes: Long,
        totalBytes: Long?,
        speedBytesPerSec: Double?,
        etaSeconds: Long?,
        updatedAtMs: Long
    )

    @Query(
        "UPDATE download_tasks SET " +
            "status = :status, " +
            "errorCode = :errorCode, " +
            "errorDetail = :errorDetail, " +
            "canResume = :canResume, " +
            "speedBytesPerSec = NULL, " +
            "etaSeconds = NULL, " +
            "updatedAtMs = :updatedAtMs " +
            "WHERE taskId = :taskId"
    )
    suspend fun updateTerminalOrPausedState(
        taskId: String,
        status: String,
        errorCode: String?,
        errorDetail: String?,
        canResume: Boolean,
        updatedAtMs: Long
    )

    @Query(
        "UPDATE download_tasks SET " +
            "status = 'COMPLETED', " +
            "progressPercent = 100.0, " +
            "downloadedBytes = :sizeBytes, " +
            "totalBytes = :sizeBytes, " +
            "speedBytesPerSec = NULL, " +
            "etaSeconds = NULL, " +
            "outputUri = :outputUri, " +
            "outputDisplayName = :displayName, " +
            "outputMimeType = :mimeType, " +
            "outputSizeBytes = :sizeBytes, " +
            "sourceUrl = '', " +
            "errorCode = NULL, " +
            "errorDetail = NULL, " +
            "canResume = 0, " +
            "updatedAtMs = :nowMs, " +
            "completedAtMs = :nowMs " +
            "WHERE taskId = :taskId"
    )
    suspend fun markCompleted(
        taskId: String,
        outputUri: String,
        displayName: String,
        mimeType: String,
        sizeBytes: Long,
        nowMs: Long
    )

    @Query(
        "UPDATE download_tasks SET " +
            "status = 'QUEUED', " +
            "queuePosition = :queuePosition, " +
            "errorCode = NULL, " +
            "errorDetail = NULL, " +
            "speedBytesPerSec = NULL, " +
            "etaSeconds = NULL, " +
            "updatedAtMs = :updatedAtMs " +
            "WHERE taskId = :taskId"
    )
    suspend fun requeueTask(taskId: String, queuePosition: Int, updatedAtMs: Long)

    @Query(
        "UPDATE download_tasks SET " +
            "status = 'PAUSED', " +
            "errorCode = 'PROCESS_INTERRUPTED', " +
            "canResume = 1, " +
            "speedBytesPerSec = NULL, " +
            "etaSeconds = NULL, " +
            "updatedAtMs = :nowMs " +
            "WHERE status IN ('PREPARING', 'DOWNLOADING', 'MERGING')"
    )
    suspend fun markActiveTasksInterruptedAsPaused(nowMs: Long): Int

    @Query(
        "UPDATE download_tasks SET " +
            "status = 'PAUSED', " +
            "downloadedBytes = :downloadedBytes, " +
            "progressPercent = :progressPercent, " +
            "errorCode = :errorCode, " +
            "errorDetail = :errorDetail, " +
            "canResume = :canResume, " +
            "speedBytesPerSec = NULL, " +
            "etaSeconds = NULL, " +
            "updatedAtMs = :nowMs " +
            "WHERE taskId = :taskId"
    )
    suspend fun updateRecoveredTaskState(
        taskId: String,
        downloadedBytes: Long,
        progressPercent: Float,
        errorCode: String,
        errorDetail: String?,
        canResume: Boolean,
        nowMs: Long
    )

    @Query("DELETE FROM download_tasks WHERE taskId = :taskId")
    suspend fun deleteById(taskId: String)

    @Query("DELETE FROM download_tasks WHERE status IN ('CANCELLED', 'FAILED')")
    suspend fun clearInactiveFailedAndCancelled()

    @Query("SELECT taskId FROM download_tasks WHERE status IN ('QUEUED', 'PREPARING', 'DOWNLOADING', 'MERGING', 'PAUSED')")
    suspend fun getRetainedTaskIds(): List<String>
}
