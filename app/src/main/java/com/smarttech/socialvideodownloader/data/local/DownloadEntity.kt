package com.smarttech.socialvideodownloader.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.domain.model.MediaType

/**
 * Phase 3 persistent Room entity representing a download history & media library entry.
 *
 * Privacy guarantee:
 * - originalUrl stores ONLY the sanitized origin page URL (never cookies, tokens, or signed CDN stream URLs).
 * - filePathOrUri stores a scoped Android content:// URI (MediaStore or FileProvider).
 */
@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["downloadDate"]),
        Index(value = ["mediaType"]),
        Index(value = ["isFavorite"]),
        Index(value = ["downloadStatus"]),
        Index(value = ["dedupeKey"])
    ]
)
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val originalUrl: String?,
    val thumbnailUrl: String?,
    val fileName: String?,
    val filePathOrUri: String?,
    val mediaType: String,
    val fileExtension: String,
    val fileSize: Long?,
    val duration: Long?,
    val resolution: String?,
    val formatId: String?,
    val downloadDate: Long = System.currentTimeMillis(),
    val downloadStatus: String,
    val isFavorite: Boolean = false,
    val platformName: String,
    val dedupeKey: String? = null,
    val mimeType: String? = null,
    val destination: String = MediaDestination.MOVIES.name,
    val isMissing: Boolean = false
) {
    fun toDomain(): LibraryMediaItem = LibraryMediaItem(
        id = id,
        title = title,
        originalUrl = originalUrl,
        thumbnailUrl = thumbnailUrl,
        fileName = fileName,
        filePathOrUri = filePathOrUri,
        mediaType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.VIDEO),
        fileExtension = fileExtension,
        fileSize = fileSize,
        duration = duration,
        resolution = resolution,
        formatId = formatId,
        downloadDate = downloadDate,
        downloadStatus = runCatching { DownloadStatus.valueOf(downloadStatus) }
            .getOrDefault(DownloadStatus.COMPLETED),
        isFavorite = isFavorite,
        platformName = platformName,
        mimeType = mimeType,
        destination = runCatching { MediaDestination.valueOf(destination) }
            .getOrDefault(MediaDestination.MOVIES),
        isMissing = isMissing
    )
}
