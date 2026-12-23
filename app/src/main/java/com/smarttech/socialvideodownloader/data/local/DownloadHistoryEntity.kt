package com.smarttech.socialvideodownloader.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Local Room entity prepared for Phase 2 download history integration.
 * Stores sanitized metadata only (never stores cookies, auth headers, or private tokens).
 */
@Entity(tableName = "download_history")
data class DownloadHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sanitizedSourceUrl: String,
    val title: String,
    val extractor: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val selectedFormatId: String?,
    val selectedExt: String?,
    val localOutputPath: String?,
    val status: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)
