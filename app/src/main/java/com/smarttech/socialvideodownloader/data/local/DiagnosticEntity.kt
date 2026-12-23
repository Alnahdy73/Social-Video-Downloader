package com.smarttech.socialvideodownloader.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local-only diagnostic event stored on device for troubleshooting.
 * Never stores cookies, authorization tokens, or raw URL query parameters.
 */
@Entity(
    tableName = "diagnostic_events",
    indices = [
        Index(value = ["timestampMs"]),
        Index(value = ["category"])
    ]
)
data class DiagnosticEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMs: Long,
    val level: String,
    val category: String,
    val code: String,
    val message: String,
    val sanitizedHost: String? = null
)
