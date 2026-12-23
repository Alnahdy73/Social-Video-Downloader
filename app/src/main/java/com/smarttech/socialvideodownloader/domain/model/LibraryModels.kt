package com.smarttech.socialvideodownloader.domain.model

enum class MediaType {
    VIDEO,
    AUDIO
}

enum class LibraryFilter {
    ALL,
    VIDEOS,
    AUDIO,
    COMPLETED,
    FAILED,
    FAVORITES
}

enum class LibrarySort {
    NEWEST,
    OLDEST,
    LARGEST,
    SMALLEST,
    ALPHABETICAL
}

enum class LibraryTab {
    VIDEOS,
    AUDIO,
    FAVORITES
}

enum class LibraryViewMode {
    GRID,
    LIST
}

enum class DownloadsSubTab {
    QUEUE,
    HISTORY
}

data class LibraryMediaItem(
    val id: Long,
    val title: String,
    val originalUrl: String?,
    val thumbnailUrl: String?,
    val fileName: String?,
    val filePathOrUri: String?,
    val mediaType: MediaType,
    val fileExtension: String,
    val fileSize: Long?,
    val duration: Long?,
    val resolution: String?,
    val formatId: String?,
    val downloadDate: Long,
    val downloadStatus: DownloadStatus,
    val isFavorite: Boolean,
    val platformName: String,
    val mimeType: String?,
    val destination: MediaDestination,
    val isMissing: Boolean = false
) {
    val isCompleted: Boolean
        get() = downloadStatus == DownloadStatus.COMPLETED

    val canPlayLocally: Boolean
        get() = isCompleted && !isMissing && !filePathOrUri.isNullOrBlank()
}

data class StorageStats(
    val totalFiles: Int = 0,
    val videoCount: Int = 0,
    val audioCount: Int = 0,
    val failedCount: Int = 0,
    val missingCount: Int = 0,
    val totalStorageBytes: Long = 0L,
    val largestFiles: List<LibraryMediaItem> = emptyList()
)

sealed class MediaRenameResult {
    data class Success(val newFileName: String, val newUri: String) : MediaRenameResult()
    data class Failure(val reason: String) : MediaRenameResult()
}

data class MediaSyncSummary(
    val checkedCount: Int,
    val missingCount: Int,
    val restoredCount: Int
)

data class BatchDeleteSummary(
    val deletedRecordsCount: Int,
    val deletedFilesCount: Int
)
