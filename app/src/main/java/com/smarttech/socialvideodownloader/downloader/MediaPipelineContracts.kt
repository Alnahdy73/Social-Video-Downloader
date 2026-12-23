package com.smarttech.socialvideodownloader.downloader

import com.smarttech.socialvideodownloader.domain.model.FormatSelection
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * Architectural contracts preparing the codebase for Phase 2:
 * - Background downloading with progress reporting
 * - FFmpeg native stream muxing (merging video-only + audio-only tracks)
 *
 * Intentionally unimplemented in Phase 1 (metadata extraction only).
 * See docs/ARCHITECTURE_AND_FFMPEG.md for the recommended Android FFmpeg integration strategy.
 */
data class DownloadTaskSpec(
    val id: String,
    val sourceUrl: String,
    val title: String,
    val selection: FormatSelection,
    val outputDirectory: File,
    val targetFileName: String
)

sealed class DownloadProgress {
    data class Queued(val taskId: String) : DownloadProgress()
    data class Running(val taskId: String, val downloadedBytes: Long, val totalBytes: Long?) : DownloadProgress()
    data class Merging(val taskId: String) : DownloadProgress()
    data class Completed(val taskId: String, val outputFile: File) : DownloadProgress()
    data class Failed(val taskId: String, val reason: String) : DownloadProgress()
    data class Cancelled(val taskId: String) : DownloadProgress()
}

data class MuxRequest(
    val videoFile: File,
    val audioFile: File,
    val outputFile: File,
    val containerExt: String = "mp4",
    val copyStreams: Boolean = true
)

sealed class MuxResult {
    data class Success(val outputFile: File) : MuxResult()
    data class Failure(val reason: String) : MuxResult()
}

interface MediaDownloader {
    fun enqueue(spec: DownloadTaskSpec): Flow<DownloadProgress>
    suspend fun cancel(taskId: String)
}

interface StreamMuxer {
    fun isAvailable(): Boolean
    suspend fun mux(request: MuxRequest): MuxResult
}
