package com.smarttech.socialvideodownloader.data.repository

import com.smarttech.socialvideodownloader.data.local.DownloadHistoryDao
import com.smarttech.socialvideodownloader.data.local.DownloadHistoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * Local download & extraction history repository (ready for Phase 3 media library expansion).
 */
class DownloadHistoryRepository(
    private val historyDao: DownloadHistoryDao
) {
    fun observeHistory(limit: Int = 50): Flow<List<DownloadHistoryEntity>> =
        historyDao.observeRecent(limit)

    suspend fun recordCompletedDownload(
        sanitizedSourceUrl: String,
        title: String,
        extractor: String,
        thumbnailUrl: String?,
        durationSeconds: Long?,
        formatId: String,
        ext: String,
        outputUri: String
    ) {
        historyDao.insert(
            DownloadHistoryEntity(
                sanitizedSourceUrl = sanitizedSourceUrl,
                title = title,
                extractor = extractor,
                thumbnailUrl = thumbnailUrl,
                durationSeconds = durationSeconds,
                selectedFormatId = formatId,
                selectedExt = ext,
                localOutputPath = outputUri,
                status = STATUS_COMPLETED
            )
        )
    }

    suspend fun deleteEntry(id: Long) = historyDao.deleteById(id)

    suspend fun clearAll() = historyDao.clearAll()

    companion object {
        const val STATUS_COMPLETED = "COMPLETED"
    }
}
