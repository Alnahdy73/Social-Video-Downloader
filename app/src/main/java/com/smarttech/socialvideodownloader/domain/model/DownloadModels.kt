package com.smarttech.socialvideodownloader.domain.model

enum class DownloadStatus {
    QUEUED,
    PREPARING,
    DOWNLOADING,
    MERGING,
    COMPLETED,
    PAUSED,
    FAILED,
    CANCELLED;

    val isActive: Boolean
        get() = this == PREPARING || this == DOWNLOADING || this == MERGING

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

enum class DownloadFormatMode {
    PROGRESSIVE,
    VIDEO_AUDIO_PAIR,
    AUDIO_ONLY
}

enum class MediaDestination {
    MOVIES,
    MUSIC
}

enum class DownloadErrorCode {
    INVALID_URL,
    UNSUPPORTED_URL,
    NETWORK_INTERRUPTED,
    SERVER_UNAVAILABLE,
    HTTP_ERROR,
    RATE_LIMITED,
    EXPIRED_OR_FORBIDDEN_URL,
    VIDEO_UNAVAILABLE,
    UNSUPPORTED_FORMAT,
    FFMPEG_UNAVAILABLE,
    FFMPEG_FAILED,
    INSUFFICIENT_STORAGE,
    STORAGE_WRITE_FAILED,
    JS_RUNTIME_UNAVAILABLE,
    YTDLP_INIT_ERROR,
    PYTHON_INIT_FAILURE,
    DUPLICATE_TASK,
    INVALID_FILENAME,
    PROCESS_INTERRUPTED,
    TIMEOUT,
    CANCELLED,
    PAUSED,
    DOWNLOAD_FAILED,
    RESTRICTED_ADULT_CONTENT
}

data class FFmpegStatus(
    val available: Boolean = false,
    val version: String? = null,
    val primaryAbi: String = "",
    val supportsMp3: Boolean = false,
    val errorDetail: String? = null
)

data class DownloadTask(
    val taskId: String,
    val dedupeKey: String,
    val sourceUrl: String,
    val sanitizedSourceUrl: String,
    val title: String,
    val thumbnailUrl: String?,
    val extractor: String,
    val durationSeconds: Long?,
    val formatId: String,
    val audioFormatId: String?,
    val formatMode: DownloadFormatMode,
    val targetContainer: String,
    val resolutionLabel: String?,
    val destination: MediaDestination,
    val status: DownloadStatus,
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
    val errorCode: DownloadErrorCode?,
    val errorDetail: String?,
    val canResume: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long?
)

data class DownloadProgressUpdate(
    val taskId: String,
    val stage: DownloadStatus,
    val streamRole: String = "single",
    val percent: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long? = null,
    val speedBytesPerSec: Double? = null,
    val etaSeconds: Long? = null
)

data class DownloadRequestSpec(
    val sourceUrl: String,
    val videoInfo: VideoInfo,
    val formatMode: DownloadFormatMode,
    val primaryFormat: VideoFormat,
    val pairedAudioFormat: VideoFormat? = null,
    val targetContainer: String,
    val destination: MediaDestination
)

enum class EnqueueOutcome {
    ENQUEUED,
    DUPLICATE
}

data class EnqueueResult(
    val outcome: EnqueueOutcome,
    val taskId: String? = null
)
