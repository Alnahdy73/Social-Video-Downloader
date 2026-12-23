package com.smarttech.socialvideodownloader.downloader.ffmpeg

import android.os.Build
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import com.smarttech.socialvideodownloader.domain.model.FFmpegStatus
import com.smarttech.socialvideodownloader.downloader.MuxRequest
import com.smarttech.socialvideodownloader.downloader.MuxResult
import com.smarttech.socialvideodownloader.downloader.StreamMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Android-compatible FFmpeg stream muxer and audio extractor backed by
 * 16KB page-size aligned FFmpegKit (com.moizhassan.ffmpeg:ffmpeg-kit-16kb:6.1.1).
 *
 * Runs strictly in-process via JNI (avoids Android 10+ W^X exec restrictions).
 * Verifies real native library loading before reporting availability.
 */
class FFmpegStreamMuxer : StreamMuxer {

    private val activeSessions = ConcurrentHashMap<String, FFmpegSession>()
    private val muxSemaphore = Semaphore(1)

    @Volatile
    private var cachedStatus: FFmpegStatus? = null

    fun clearCachedStatus() {
        cachedStatus = null
    }

    fun getStatus(forceRefresh: Boolean = false): FFmpegStatus {
        if (!forceRefresh) cachedStatus?.let { return it }
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val status = try {
            val version = FFmpegKitConfig.getFFmpegVersion()?.trim()
            val available = !version.isNullOrEmpty()
            FFmpegStatus(
                available = available,
                version = version?.takeIf { it.isNotEmpty() },
                primaryAbi = primaryAbi,
                supportsMp3 = available,
                errorDetail = if (available) null else "FFmpeg native library returned no version"
            )
        } catch (t: Throwable) {
            FFmpegStatus(
                available = false,
                version = null,
                primaryAbi = primaryAbi,
                supportsMp3 = false,
                errorDetail = t::class.java.simpleName
            )
        }
        cachedStatus = status
        return status
    }

    override fun isAvailable(): Boolean = getStatus().available

    override suspend fun mux(request: MuxRequest): MuxResult =
        muxWithTaskId(taskId = null, request = request)

    suspend fun muxWithTaskId(taskId: String?, request: MuxRequest): MuxResult =
        withContext(Dispatchers.IO) {
            if (!isAvailable()) {
                return@withContext MuxResult.Failure("FFmpeg native library is not available on this device/ABI.")
            }
            if (!request.videoFile.isFile || !request.audioFile.isFile) {
                return@withContext MuxResult.Failure("One or both input stream files are missing.")
            }

            request.outputFile.parentFile?.mkdirs()

            // First attempt: lossless stream copy (fast, preserves original quality)
            val copyArgs = buildMuxArgs(
                videoPath = request.videoFile.absolutePath,
                audioPath = request.audioFile.absolutePath,
                outputPath = request.outputFile.absolutePath,
                containerExt = request.containerExt,
                transcodeAudioToAac = false
            )
            val firstSession = executeTracked(taskId, copyArgs)
            val firstCode = firstSession.returnCode

            if (ReturnCode.isSuccess(firstCode) && isValidOutputFile(request.outputFile)) {
                return@withContext MuxResult.Success(request.outputFile)
            }
            if (ReturnCode.isCancel(firstCode)) {
                request.outputFile.delete()
                return@withContext MuxResult.Failure("CANCELLED")
            }

            // Fallback for MP4 when source audio codec (e.g. Opus) is incompatible with MP4 container
            if (request.containerExt.equals("mp4", ignoreCase = true)) {
                request.outputFile.delete()
                val fallbackArgs = buildMuxArgs(
                    videoPath = request.videoFile.absolutePath,
                    audioPath = request.audioFile.absolutePath,
                    outputPath = request.outputFile.absolutePath,
                    containerExt = "mp4",
                    transcodeAudioToAac = true
                )
                val secondSession = executeTracked(taskId, fallbackArgs)
                val secondCode = secondSession.returnCode
                if (ReturnCode.isSuccess(secondCode) && isValidOutputFile(request.outputFile)) {
                    return@withContext MuxResult.Success(request.outputFile)
                }
                if (ReturnCode.isCancel(secondCode)) {
                    request.outputFile.delete()
                    return@withContext MuxResult.Failure("CANCELLED")
                }
                return@withContext MuxResult.Failure(
                    "FFmpeg merge failed (code=${secondCode?.value ?: -1})"
                )
            }

            MuxResult.Failure("FFmpeg merge failed (code=${firstCode?.value ?: -1})")
        }

    suspend fun extractOrConvertAudio(
        taskId: String?,
        inputFile: File,
        outputFile: File,
        targetExt: String
    ): MuxResult = withContext(Dispatchers.IO) {
        if (!isAvailable()) {
            return@withContext MuxResult.Failure("FFmpeg native library is not available on this device/ABI.")
        }
        if (!inputFile.isFile) {
            return@withContext MuxResult.Failure("Input audio stream file is missing.")
        }

        outputFile.parentFile?.mkdirs()
        val ext = targetExt.lowercase()

        val args = when (ext) {
            "mp3" -> arrayOf(
                "-y", "-hide_banner", "-loglevel", "error",
                "-i", inputFile.absolutePath,
                "-vn", "-codec:a", "libmp3lame", "-q:a", "2",
                outputFile.absolutePath
            )
            "m4a" -> {
                // Attempt stream copy first (zero quality loss for AAC/m4a inputs)
                val copyArgs = arrayOf(
                    "-y", "-hide_banner", "-loglevel", "error",
                    "-i", inputFile.absolutePath,
                    "-vn", "-c:a", "copy", "-movflags", "+faststart",
                    outputFile.absolutePath
                )
                val copySession = executeTracked(taskId, copyArgs)
                if (ReturnCode.isSuccess(copySession.returnCode) && isValidOutputFile(outputFile)) {
                    return@withContext MuxResult.Success(outputFile)
                }
                if (ReturnCode.isCancel(copySession.returnCode)) {
                    outputFile.delete()
                    return@withContext MuxResult.Failure("CANCELLED")
                }
                outputFile.delete()
                arrayOf(
                    "-y", "-hide_banner", "-loglevel", "error",
                    "-i", inputFile.absolutePath,
                    "-vn", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart",
                    outputFile.absolutePath
                )
            }
            else -> return@withContext MuxResult.Failure("Unsupported audio extraction target: $ext")
        }

        val session = executeTracked(taskId, args)
        val code = session.returnCode
        if (ReturnCode.isSuccess(code) && isValidOutputFile(outputFile)) {
            MuxResult.Success(outputFile)
        } else if (ReturnCode.isCancel(code)) {
            outputFile.delete()
            MuxResult.Failure("CANCELLED")
        } else {
            outputFile.delete()
            MuxResult.Failure("FFmpeg audio conversion failed (code=${code?.value ?: -1})")
        }
    }

    fun cancelTaskSession(taskId: String) {
        activeSessions.remove(taskId)?.let { session ->
            runCatching { FFmpegKit.cancel(session.sessionId) }
        }
    }

    private suspend fun executeTracked(taskId: String?, args: Array<String>): FFmpegSession =
        muxSemaphore.withPermit {
            suspendCancellableCoroutine { continuation ->
                val resumed = AtomicBoolean(false)
                lateinit var session: FFmpegSession
                session = FFmpegKit.executeWithArgumentsAsync(args) { completedSession ->
                    if (taskId != null) activeSessions.remove(taskId, completedSession)
                    if (resumed.compareAndSet(false, true) && continuation.isActive) {
                        continuation.resume(completedSession)
                    }
                }
                if (taskId != null) activeSessions[taskId] = session
                continuation.invokeOnCancellation {
                    if (taskId != null) activeSessions.remove(taskId, session)
                    runCatching { FFmpegKit.cancel(session.sessionId) }
                }
            }
        }

    private fun isValidOutputFile(file: File): Boolean = file.isFile && file.length() > 0L

    companion object {
        fun buildMuxArgs(
            videoPath: String,
            audioPath: String,
            outputPath: String,
            containerExt: String,
            transcodeAudioToAac: Boolean
        ): Array<String> {
            val base = mutableListOf(
                "-y", "-hide_banner", "-loglevel", "error",
                "-i", videoPath,
                "-i", audioPath,
                "-map", "0:v:0",
                "-map", "1:a:0"
            )
            if (transcodeAudioToAac) {
                base += listOf("-c:v", "copy", "-c:a", "aac", "-b:a", "192k")
            } else {
                base += listOf("-c", "copy")
            }
            if (containerExt.equals("mp4", ignoreCase = true)) {
                base += listOf("-movflags", "+faststart")
            }
            base += outputPath
            return base.toTypedArray()
        }
    }
}
