package com.smarttech.socialvideodownloader.domain.repository

import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult

/**
 * Extraction repository contract independent of UI and Python/Chaquopy implementation details.
 */
interface VideoExtractionRepository {
    suspend fun extractVideoInfo(url: String): ExtractionResult
    suspend fun getEngineStatus(): EngineStatus
}
