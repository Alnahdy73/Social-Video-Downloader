package com.smarttech.socialvideodownloader.data.repository

import com.smarttech.socialvideodownloader.data.local.DownloadDao
import com.smarttech.socialvideodownloader.data.local.DownloadEntity
import com.smarttech.socialvideodownloader.domain.model.BatchDeleteSummary
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.domain.model.MediaRenameResult
import com.smarttech.socialvideodownloader.domain.model.MediaSyncSummary
import com.smarttech.socialvideodownloader.domain.model.MediaType
import com.smarttech.socialvideodownloader.downloader.storage.MediaStorageManager
import com.smarttech.socialvideodownloader.utils.FilenameSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Phase 3 repository managing Download History, Local Media Library, Favorites,
 * file verification/sync, safe renaming, and decoupled record vs. physical file deletion.
 */
class DownloadRepository(
    private val downloadDao: DownloadDao,
    private val storageManager: MediaStorageManager
) {
    val allItemsFlow: Flow<List<LibraryMediaItem>> = downloadDao.observeAll()
        .map { rows -> rows.map { it.toDomain() } }

    val completedItemsFlow: Flow<List<LibraryMediaItem>> = downloadDao.observeCompleted()
        .map { rows -> rows.map { it.toDomain() } }

    val favoritesFlow: Flow<List<LibraryMediaItem>> = downloadDao.observeFavorites()
        .map { rows -> rows.map { it.toDomain() } }

    fun searchFlow(query: String): Flow<List<LibraryMediaItem>> = downloadDao.search(query)
        .map { rows -> rows.map { it.toDomain() } }

    suspend fun recordCompletedTask(
        task: DownloadTask,
        outputUri: String,
        displayName: String,
        mimeType: String,
        sizeBytes: Long,
        completedAtMs: Long
    ): Long = withContext(Dispatchers.IO) {
        val mediaType = if (task.formatMode == DownloadFormatMode.AUDIO_ONLY ||
            task.destination == MediaDestination.MUSIC ||
            mimeType.startsWith("audio/", ignoreCase = true)
        ) {
            MediaType.AUDIO
        } else {
            MediaType.VIDEO
        }

        downloadDao.insertIfNotDuplicate(
            DownloadEntity(
                title = task.title,
                originalUrl = task.sanitizedSourceUrl.takeIf { it.isNotBlank() },
                thumbnailUrl = task.thumbnailUrl,
                fileName = displayName,
                filePathOrUri = outputUri,
                mediaType = mediaType.name,
                fileExtension = task.targetContainer.lowercase(),
                fileSize = sizeBytes,
                duration = task.durationSeconds,
                resolution = task.resolutionLabel,
                formatId = task.formatId,
                downloadDate = completedAtMs,
                downloadStatus = DownloadStatus.COMPLETED.name,
                isFavorite = false,
                platformName = task.extractor,
                dedupeKey = task.dedupeKey,
                mimeType = mimeType,
                destination = task.destination.name,
                isMissing = false
            )
        )
    }

    suspend fun recordTerminalFailureOrCancel(
        task: DownloadTask,
        status: DownloadStatus,
        nowMs: Long
    ): Long = withContext(Dispatchers.IO) {
        val mediaType = if (task.formatMode == DownloadFormatMode.AUDIO_ONLY ||
            task.destination == MediaDestination.MUSIC
        ) {
            MediaType.AUDIO
        } else {
            MediaType.VIDEO
        }
        downloadDao.insertIfNotDuplicate(
            DownloadEntity(
                title = task.title,
                originalUrl = task.sanitizedSourceUrl.takeIf { it.isNotBlank() },
                thumbnailUrl = task.thumbnailUrl,
                fileName = task.outputDisplayName,
                filePathOrUri = null,
                mediaType = mediaType.name,
                fileExtension = task.targetContainer.lowercase(),
                fileSize = task.totalBytes,
                duration = task.durationSeconds,
                resolution = task.resolutionLabel,
                formatId = task.formatId,
                downloadDate = nowMs,
                downloadStatus = status.name,
                isFavorite = false,
                platformName = task.extractor,
                dedupeKey = task.dedupeKey,
                mimeType = task.outputMimeType,
                destination = task.destination.name,
                isMissing = false
            )
        )
    }

    suspend fun toggleFavorite(id: Long): Boolean = withContext(Dispatchers.IO) {
        val existing = downloadDao.getById(id) ?: return@withContext false
        val next = !existing.isFavorite
        downloadDao.setFavorite(id, next)
        next
    }

    /**
     * Removes ONLY the database record. The physical media file remains untouched on device storage.
     */
    suspend fun removeHistoryRecordOnly(id: Long): Boolean = withContext(Dispatchers.IO) {
        downloadDao.deleteById(id) > 0
    }

    /**
     * Permanently deletes the physical media file (if accessible) and removes its database entry.
     */
    suspend fun deletePhysicalFileAndRecord(id: Long): BatchDeleteSummary = withContext(Dispatchers.IO) {
        val entity = downloadDao.getById(id) ?: return@withContext BatchDeleteSummary(0, 0)
        val fileDeleted = if (!entity.filePathOrUri.isNullOrBlank()) {
            storageManager.deleteSavedMedia(entity.filePathOrUri)
        } else {
            false
        }
        val rows = downloadDao.deleteById(id)
        BatchDeleteSummary(
            deletedRecordsCount = rows,
            deletedFilesCount = if (fileDeleted) 1 else 0
        )
    }

    /**
     * Batch delete selected entries. Only deletes physical files when [deletePhysicalFiles] is true.
     */
    suspend fun deleteMultiple(
        ids: Set<Long>,
        deletePhysicalFiles: Boolean
    ): BatchDeleteSummary = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext BatchDeleteSummary(0, 0)
        val idList = ids.toList()
        var deletedFiles = 0
        if (deletePhysicalFiles) {
            val entities = downloadDao.getByIds(idList)
            entities.forEach { entity ->
                if (!entity.filePathOrUri.isNullOrBlank() &&
                    storageManager.deleteSavedMedia(entity.filePathOrUri)
                ) {
                    deletedFiles++
                }
            }
        }
        val rows = downloadDao.deleteByIds(idList)
        BatchDeleteSummary(deletedRecordsCount = rows, deletedFilesCount = deletedFiles)
    }

    /**
     * Removes completed history records ONLY. Never deletes physical media files from disk.
     */
    suspend fun clearCompletedHistoryRecordsOnly(): Int = withContext(Dispatchers.IO) {
        downloadDao.clearCompletedRecordsOnly()
    }

    suspend fun renameMediaItem(id: Long, rawNewTitle: String): MediaRenameResult =
        withContext(Dispatchers.IO) {
            val entity = downloadDao.getById(id)
                ?: return@withContext MediaRenameResult.Failure("Item not found")
            val sanitizedTitle = FilenameSanitizer.sanitizeBaseName(
                rawNewTitle,
                fallbackPrefix = if (entity.mediaType == MediaType.AUDIO.name) "audio" else "video"
            )
            val destination = runCatching { MediaDestination.valueOf(entity.destination) }
                .getOrDefault(MediaDestination.MOVIES)

            if (entity.filePathOrUri.isNullOrBlank() || entity.downloadStatus != DownloadStatus.COMPLETED.name) {
                val fakeName = "$sanitizedTitle.${entity.fileExtension.lowercase()}"
                downloadDao.updateFileMetadata(id, sanitizedTitle, fakeName, entity.filePathOrUri.orEmpty())
                return@withContext MediaRenameResult.Success(fakeName, entity.filePathOrUri.orEmpty())
            }

            when (val outcome = storageManager.renameSavedMedia(
                uriString = entity.filePathOrUri,
                newBaseTitle = sanitizedTitle,
                extension = entity.fileExtension,
                destination = destination
            )) {
                is MediaStorageManager.MediaRenameOutcome.Success -> {
                    downloadDao.updateFileMetadata(
                        id = id,
                        newTitle = sanitizedTitle,
                        newFileName = outcome.newDisplayName,
                        newUri = outcome.newUriString
                    )
                    MediaRenameResult.Success(outcome.newDisplayName, outcome.newUriString)
                }
                is MediaStorageManager.MediaRenameOutcome.Failure -> {
                    MediaRenameResult.Failure(outcome.reason)
                }
            }
        }

    /**
     * Verifies every completed DB record against MediaStore/FileProvider without crashing on
     * deleted/moved/inaccessible files. Updates [DownloadEntity.isMissing] and refreshes file metadata.
     */
    suspend fun syncAndDetectMissingFiles(): MediaSyncSummary = withContext(Dispatchers.IO) {
        val completed = downloadDao.getAllCompletedSnapshot()
        var missingCount = 0
        var restoredCount = 0

        completed.forEach { entity ->
            val check = storageManager.verifyMediaUriExists(entity.filePathOrUri)
            val nowMissing = !check.exists
            if (nowMissing) missingCount++
            if (entity.isMissing && !nowMissing) restoredCount++

            if (nowMissing != entity.isMissing ||
                (check.sizeBytes != null && check.sizeBytes != entity.fileSize) ||
                (!check.displayName.isNullOrBlank() && check.displayName != entity.fileName)
            ) {
                downloadDao.updateAvailability(
                    id = entity.id,
                    isMissing = nowMissing,
                    refreshedSize = check.sizeBytes,
                    refreshedName = check.displayName
                )
            }
        }

        MediaSyncSummary(
            checkedCount = completed.size,
            missingCount = missingCount,
            restoredCount = restoredCount
        )
    }
}
