package com.smarttech.socialvideodownloader.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.domain.model.MediaDestination

/**
 * Persistent Room entity representing a download queue item.
 * Keeps local sourceUrl strictly for active/paused/retryable tasks and clears it
 * upon completion or cancellation for privacy minimization.
 */
@Entity(
    tableName = "download_tasks",
    indices = [
        Index(value = ["dedupeKey"]),
        Index(value = ["status", "queuePosition"])
    ]
)
data class DownloadTaskEntity(
    @PrimaryKey val taskId: String,
    val dedupeKey: String,
    val sourceUrl: String,
    val sanitizedSourceUrl: String,
    val title: String,
    val thumbnailUrl: String?,
    val extractor: String,
    val durationSeconds: Long?,
    val formatId: String,
    val audioFormatId: String?,
    val formatMode: String,
    val targetContainer: String,
    val resolutionLabel: String?,
    val destination: String,
    val status: String,
    val queuePosition: Int,
    val progressPercent: Float,
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val speedBytesPerSec: Double?,
    val etaSeconds: Long?,
    val outputUri: String?,
    val outputDisplayName: String?,
    val outputMimeType: String?,
    val outputSizeBytes: Long?,
    val errorCode: String?,
    val errorDetail: String?,
    val canResume: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long?
) {
    fun toDomain(): DownloadTask = DownloadTask(
        taskId = taskId,
        dedupeKey = dedupeKey,
        sourceUrl = sourceUrl,
        sanitizedSourceUrl = sanitizedSourceUrl,
        title = title,
        thumbnailUrl = thumbnailUrl,
        extractor = extractor,
        durationSeconds = durationSeconds,
        formatId = formatId,
        audioFormatId = audioFormatId,
        formatMode = runCatching { DownloadFormatMode.valueOf(formatMode) }
            .getOrDefault(DownloadFormatMode.PROGRESSIVE),
        targetContainer = targetContainer,
        resolutionLabel = resolutionLabel,
        destination = runCatching { MediaDestination.valueOf(destination) }
            .getOrDefault(MediaDestination.MOVIES),
        status = runCatching { DownloadStatus.valueOf(status) }
            .getOrDefault(DownloadStatus.QUEUED),
        queuePosition = queuePosition,
        progressPercent = progressPercent,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        speedBytesPerSec = speedBytesPerSec,
        etaSeconds = etaSeconds,
        outputUri = outputUri,
        outputDisplayName = outputDisplayName,
        outputMimeType = outputMimeType,
        outputSizeBytes = outputSizeBytes,
        errorCode = errorCode?.let { raw ->
            runCatching { DownloadErrorCode.valueOf(raw) }.getOrNull()
        },
        errorDetail = errorDetail,
        canResume = canResume,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        completedAtMs = completedAtMs
    )
}
