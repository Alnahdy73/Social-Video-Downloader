package com.smarttech.socialvideodownloader.downloader.engine

import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadProgressUpdate
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.downloader.MuxRequest
import com.smarttech.socialvideodownloader.downloader.MuxResult
import com.smarttech.socialvideodownloader.downloader.ffmpeg.FFmpegStreamMuxer
import com.smarttech.socialvideodownloader.downloader.storage.MediaStorageManager
import com.smarttech.socialvideodownloader.downloader.storage.SavedMediaResult
import com.smarttech.socialvideodownloader.python.PythonEngineManager
import com.smarttech.socialvideodownloader.utils.FilenameSanitizer
import com.smarttech.socialvideodownloader.utils.NetworkChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class DownloadExecutionResult {
    data class Completed(val saved: SavedMediaResult) : DownloadExecutionResult()
    data class Paused(
        val downloadedBytes: Long,
        val totalBytes: Long?,
        val canResume: Boolean
    ) : DownloadExecutionResult()
    data object Cancelled : DownloadExecutionResult()
    data class Failed(
        val code: DownloadErrorCode,
        val detail: String?,
        val downloadedBytes: Long,
        val totalBytes: Long?,
        val canResume: Boolean
    ) : DownloadExecutionResult()
}

/**
 * Orchestrates one local download task end-to-end:
 * 1. Network & storage verification.
 * 2. Python yt-dlp download with real-time progress hooks.
 * 3. Optional FFmpegKit native muxing (video-only + audio-only) or audio conversion (M4A/MP3).
 * 4. Atomic MediaStore save with IS_PENDING verification.
 * 5. Temp directory cleanup (or .part preservation on PAUSED).
 */
class DownloadEngine(
    private val pythonEngineManager: PythonEngineManager,
    private val ffmpegStreamMuxer: FFmpegStreamMuxer,
    private val storageManager: MediaStorageManager,
    private val networkChecker: NetworkChecker
) {

    suspend fun execute(
        task: DownloadTask,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): DownloadExecutionResult = withContext(Dispatchers.IO) {
        if (!networkChecker.isNetworkAvailable()) {
            return@withContext DownloadExecutionResult.Failed(
                code = DownloadErrorCode.NETWORK_INTERRUPTED,
                detail = "No internet connection available",
                downloadedBytes = task.downloadedBytes,
                totalBytes = task.totalBytes,
                canResume = true
            )
        }

        if (!storageManager.hasSufficientStorage(task.totalBytes)) {
            return@withContext DownloadExecutionResult.Failed(
                code = DownloadErrorCode.INSUFFICIENT_STORAGE,
                detail = "Insufficient free device storage",
                downloadedBytes = task.downloadedBytes,
                totalBytes = task.totalBytes,
                canResume = false
            )
        }

        val requiresMuxOrConvert = task.formatMode == DownloadFormatMode.VIDEO_AUDIO_PAIR ||
            (task.formatMode == DownloadFormatMode.AUDIO_ONLY &&
                (task.targetContainer.equals("mp3", ignoreCase = true) ||
                    task.targetContainer.equals("m4a", ignoreCase = true)))

        if (task.formatMode == DownloadFormatMode.VIDEO_AUDIO_PAIR && !ffmpegStreamMuxer.isAvailable()) {
            return@withContext DownloadExecutionResult.Failed(
                code = DownloadErrorCode.FFMPEG_UNAVAILABLE,
                detail = ffmpegStreamMuxer.getStatus().errorDetail ?: "FFmpeg unavailable",
                downloadedBytes = 0L,
                totalBytes = task.totalBytes,
                canResume = false
            )
        }

        val taskDir = storageManager.getTaskTempDir(task.taskId)

        val separateVideoId = if (task.formatMode == DownloadFormatMode.VIDEO_AUDIO_PAIR) task.formatId else null
        val separateAudioId = if (task.formatMode == DownloadFormatMode.VIDEO_AUDIO_PAIR) task.audioFormatId else null
        val formatExpr = if (task.formatMode == DownloadFormatMode.PROGRESSIVE) {
            task.formatId.ifBlank { "best[ext=mp4]/best" }
        } else {
            task.formatId.ifBlank { "best" }
        }

        val outcome = try {
            pythonEngineManager.downloadMedia(
                url = task.sourceUrl,
                formatExpression = formatExpr,
                taskDir = taskDir.absolutePath,
                taskId = task.taskId,
                separateVideoId = separateVideoId,
                separateAudioId = separateAudioId,
                expectedTotalBytes = task.totalBytes,
                allowResume = true,
                onProgress = onProgress
            )
        } catch (ce: CancellationException) {
            throw ce
        }

        when (outcome) {
            is PythonDownloadOutcome.Paused -> {
                DownloadExecutionResult.Paused(
                    downloadedBytes = outcome.downloadedBytes,
                    totalBytes = outcome.totalBytes,
                    canResume = outcome.canResume
                )
            }
            PythonDownloadOutcome.Cancelled -> {
                storageManager.deleteTaskTempDir(task.taskId)
                DownloadExecutionResult.Cancelled
            }
            is PythonDownloadOutcome.Failed -> {
                if (!outcome.canResume) {
                    storageManager.deleteTaskTempDir(task.taskId)
                }
                DownloadExecutionResult.Failed(
                    code = outcome.code,
                    detail = outcome.detail,
                    downloadedBytes = outcome.downloadedBytes,
                    totalBytes = outcome.totalBytes,
                    canResume = outcome.canResume
                )
            }
            is PythonDownloadOutcome.Downloaded -> {
                finalizeDownloadedMedia(task, taskDir, outcome, requiresMuxOrConvert, onProgress)
            }
        }
    }

    private suspend fun finalizeDownloadedMedia(
        task: DownloadTask,
        taskDir: File,
        outcome: PythonDownloadOutcome.Downloaded,
        requiresMuxOrConvert: Boolean,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): DownloadExecutionResult {
        val targetExt = task.targetContainer.lowercase().ifBlank { outcome.detectedExt ?: "mp4" }

        val finalLocalFile: File = try {
            when {
                // Separate adaptive video + audio -> native FFmpegKit mux
                !outcome.videoPath.isNullOrBlank() && !outcome.audioPath.isNullOrBlank() -> {
                    onProgress(
                        DownloadProgressUpdate(
                            taskId = task.taskId,
                            stage = DownloadStatus.MERGING,
                            streamRole = "merge",
                            percent = 95f,
                            downloadedBytes = outcome.downloadedBytes,
                            totalBytes = outcome.totalBytes
                        )
                    )
                    val mergedFile = File(taskDir, "merged_output.$targetExt")
                    val muxResult = ffmpegStreamMuxer.muxWithTaskId(
                        taskId = task.taskId,
                        request = MuxRequest(
                            videoFile = File(outcome.videoPath),
                            audioFile = File(outcome.audioPath),
                            outputFile = mergedFile,
                            containerExt = targetExt,
                            copyStreams = true
                        )
                    )
                    when (muxResult) {
                        is MuxResult.Success -> muxResult.outputFile
                        is MuxResult.Failure -> {
                            if (muxResult.reason == "CANCELLED") {
                                storageManager.deleteTaskTempDir(task.taskId)
                                return DownloadExecutionResult.Cancelled
                            }
                            return DownloadExecutionResult.Failed(
                                code = DownloadErrorCode.FFMPEG_FAILED,
                                detail = muxResult.reason,
                                downloadedBytes = outcome.downloadedBytes,
                                totalBytes = outcome.totalBytes,
                                canResume = false
                            )
                        }
                    }
                }
                // Audio extraction / transcode (M4A or MP3) when source differs or conversion requested
                !outcome.singlePath.isNullOrBlank() &&
                    task.formatMode == DownloadFormatMode.AUDIO_ONLY &&
                    requiresMuxOrConvert &&
                    !outcome.detectedExt.equals(targetExt, ignoreCase = true) -> {
                    if (!ffmpegStreamMuxer.isAvailable()) {
                        // Fall back cleanly to original audio container if FFmpeg is unavailable
                        File(outcome.singlePath)
                    } else {
                        onProgress(
                            DownloadProgressUpdate(
                                taskId = task.taskId,
                                stage = DownloadStatus.MERGING,
                                streamRole = "audio_convert",
                                percent = 96f,
                                downloadedBytes = outcome.downloadedBytes,
                                totalBytes = outcome.totalBytes
                            )
                        )
                        val convertedFile = File(taskDir, "converted_audio.$targetExt")
                        val convResult = ffmpegStreamMuxer.extractOrConvertAudio(
                            taskId = task.taskId,
                            inputFile = File(outcome.singlePath),
                            outputFile = convertedFile,
                            targetExt = targetExt
                        )
                        when (convResult) {
                            is MuxResult.Success -> convResult.outputFile
                            is MuxResult.Failure -> {
                                if (convResult.reason == "CANCELLED") {
                                    storageManager.deleteTaskTempDir(task.taskId)
                                    return DownloadExecutionResult.Cancelled
                                }
                                return DownloadExecutionResult.Failed(
                                    code = DownloadErrorCode.FFMPEG_FAILED,
                                    detail = convResult.reason,
                                    downloadedBytes = outcome.downloadedBytes,
                                    totalBytes = outcome.totalBytes,
                                    canResume = false
                                )
                            }
                        }
                    }
                }
                !outcome.singlePath.isNullOrBlank() -> File(outcome.singlePath)
                else -> {
                    return DownloadExecutionResult.Failed(
                        code = DownloadErrorCode.DOWNLOAD_FAILED,
                        detail = "No output stream produced",
                        downloadedBytes = 0L,
                        totalBytes = outcome.totalBytes,
                        canResume = false
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            return DownloadExecutionResult.Failed(
                code = DownloadErrorCode.FFMPEG_FAILED,
                detail = e::class.java.simpleName,
                downloadedBytes = outcome.downloadedBytes,
                totalBytes = outcome.totalBytes,
                canResume = false
            )
        }

        val resolvedExt = finalLocalFile.extension.lowercase().ifBlank { targetExt }
        val safeQualityTag = task.resolutionLabel?.takeIf {
            FilenameSanitizer.sanitizeBaseName(it).isNotBlank()
        }

        val savedResult = storageManager.saveToMediaStore(
            sourceFile = finalLocalFile,
            rawTitle = task.title,
            extension = resolvedExt,
            qualityTag = safeQualityTag,
            destination = task.destination
        )

        return savedResult.fold(
            onSuccess = { saved ->
                storageManager.deleteTaskTempDir(task.taskId)
                onProgress(
                    DownloadProgressUpdate(
                        taskId = task.taskId,
                        stage = DownloadStatus.COMPLETED,
                        percent = 100f,
                        downloadedBytes = saved.sizeBytes,
                        totalBytes = saved.sizeBytes
                    )
                )
                DownloadExecutionResult.Completed(saved)
            },
            onFailure = { err ->
                storageManager.deleteTaskTempDir(task.taskId)
                DownloadExecutionResult.Failed(
                    code = DownloadErrorCode.STORAGE_WRITE_FAILED,
                    detail = err::class.java.simpleName,
                    downloadedBytes = outcome.downloadedBytes,
                    totalBytes = outcome.totalBytes,
                    canResume = false
                )
            }
        )
    }

    fun requestPause(taskId: String) {
        pythonEngineManager.pauseDownloadAsync(taskId)
    }

    fun requestCancel(taskId: String) {
        pythonEngineManager.cancelDownloadAsync(taskId)
        ffmpegStreamMuxer.cancelTaskSession(taskId)
    }
}
