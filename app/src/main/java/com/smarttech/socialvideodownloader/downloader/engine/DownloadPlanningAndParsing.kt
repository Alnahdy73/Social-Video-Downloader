package com.smarttech.socialvideodownloader.downloader.engine

import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadProgressUpdate
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.FormatCategory
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * Pure-JVM helpers for building safe yt-dlp format expressions, deduplication keys,
 * and parsing progress/result JSON payloads from downloader_service.py.
 */
object DownloadFormatPlanner {

    fun buildFormatExpression(
        mode: DownloadFormatMode,
        primaryFormat: VideoFormat,
        targetContainer: String
    ): String {
        return when (mode) {
            DownloadFormatMode.PROGRESSIVE -> {
                if (primaryFormat.formatId.isNotBlank()) {
                    primaryFormat.formatId
                } else if (targetContainer.equals("mp4", ignoreCase = true)) {
                    "best[ext=mp4]/best"
                } else {
                    "best"
                }
            }
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> {
                // Separate streams are downloaded independently by ID for native FFmpegKit muxing
                primaryFormat.formatId.ifBlank { "bestvideo" }
            }
            DownloadFormatMode.AUDIO_ONLY -> {
                primaryFormat.formatId.ifBlank { "bestaudio/best" }
            }
        }
    }

    fun buildDedupeKey(
        normalizedUrl: String,
        formatMode: DownloadFormatMode,
        formatId: String,
        audioFormatId: String?,
        targetContainer: String
    ): String {
        val cleanUrl = normalizedUrl.trim()
        val audioPart = audioFormatId?.trim().orEmpty()
        return "$cleanUrl|${formatMode.name}|$formatId|$audioPart|${targetContainer.lowercase()}"
    }

    fun suggestBestAudioFormat(videoInfo: VideoInfo, targetContainer: String): VideoFormat? {
        val audioList = videoInfo.audioOnlyFormats
        if (audioList.isEmpty()) return null
        if (targetContainer.equals("mp4", ignoreCase = true)) {
            audioList.firstOrNull {
                it.ext.equals("m4a", ignoreCase = true) ||
                    (it.acodec?.startsWith("mp4a", ignoreCase = true) == true)
            }?.let { return it }
        } else if (targetContainer.equals("webm", ignoreCase = true)) {
            audioList.firstOrNull {
                it.ext.equals("webm", ignoreCase = true) ||
                    (it.acodec?.contains("opus", ignoreCase = true) == true)
            }?.let { return it }
        }
        return audioList.first()
    }

    fun buildResolutionLabel(spec: DownloadRequestSpec): String? {
        return when (spec.formatMode) {
            DownloadFormatMode.AUDIO_ONLY -> {
                MetadataFormatters.formatBitrate(
                    spec.primaryFormat.abrKbps ?: spec.primaryFormat.tbrKbps
                ) ?: spec.primaryFormat.formatNote
            }
            else -> MetadataFormatters.formatShortResolution(spec.primaryFormat)
        }
    }

    fun defaultDestinationFor(mode: DownloadFormatMode): MediaDestination {
        return if (mode == DownloadFormatMode.AUDIO_ONLY) {
            MediaDestination.MUSIC
        } else {
            MediaDestination.MOVIES
        }
    }

    fun isMp4StreamCopyCompatible(vcodec: String?, acodec: String?): Boolean {
        val vOk = vcodec.isNullOrBlank() ||
            vcodec.startsWith("avc", ignoreCase = true) ||
            vcodec.startsWith("h264", ignoreCase = true) ||
            vcodec.startsWith("hev", ignoreCase = true) ||
            vcodec.startsWith("hvc", ignoreCase = true) ||
            vcodec.startsWith("mp4v", ignoreCase = true) ||
            vcodec.startsWith("av01", ignoreCase = true)
        val aOk = acodec.isNullOrBlank() ||
            acodec.startsWith("mp4a", ignoreCase = true) ||
            acodec.startsWith("aac", ignoreCase = true) ||
            acodec.startsWith("mp3", ignoreCase = true)
        return vOk && aOk
    }

    fun buildQuickVideoSpec(
        sourceUrl: String,
        videoInfo: VideoInfo,
        ffmpegAvailable: Boolean
    ): DownloadRequestSpec? {
        val cleanProgressive = videoInfo.bestCleanProgressiveVideoFormat
        val bestVideoOnly = videoInfo.videoOnlyFormats.firstOrNull { !it.isWatermarked }
            ?: videoInfo.videoOnlyFormats.firstOrNull()
        val bestAudio = videoInfo.audioOnlyFormats.firstOrNull()

        val shouldUseHdMerge = ffmpegAvailable &&
            bestVideoOnly != null &&
            bestAudio != null &&
            (cleanProgressive == null || (bestVideoOnly.height ?: 0) > (cleanProgressive.height ?: 0))

        return if (shouldUseHdMerge && bestVideoOnly != null) {
            val container = if (bestVideoOnly.ext.equals("webm", ignoreCase = true)) "webm" else "mp4"
            val pairedAudio = suggestBestAudioFormat(videoInfo, container) ?: bestAudio
            DownloadRequestSpec(
                sourceUrl = sourceUrl,
                videoInfo = videoInfo,
                formatMode = DownloadFormatMode.VIDEO_AUDIO_PAIR,
                primaryFormat = bestVideoOnly,
                pairedAudioFormat = pairedAudio,
                targetContainer = container,
                destination = MediaDestination.MOVIES
            )
        } else if (cleanProgressive != null) {
            DownloadRequestSpec(
                sourceUrl = sourceUrl,
                videoInfo = videoInfo,
                formatMode = DownloadFormatMode.PROGRESSIVE,
                primaryFormat = cleanProgressive,
                pairedAudioFormat = null,
                targetContainer = cleanProgressive.ext.lowercase().ifBlank { "mp4" },
                destination = MediaDestination.MOVIES
            )
        } else {
            null
        }
    }

    fun buildQuickAudioSpec(
        sourceUrl: String,
        videoInfo: VideoInfo,
        ffmpegAvailable: Boolean
    ): DownloadRequestSpec? {
        val bestAudio = videoInfo.bestAudioFormat ?: return null
        val container = if (ffmpegAvailable) "m4a" else bestAudio.ext.lowercase().ifBlank { "m4a" }
        return DownloadRequestSpec(
            sourceUrl = sourceUrl,
            videoInfo = videoInfo,
            formatMode = DownloadFormatMode.AUDIO_ONLY,
            primaryFormat = bestAudio,
            pairedAudioFormat = null,
            targetContainer = container,
            destination = MediaDestination.MUSIC
        )
    }

    fun buildQuickWatermarkSpec(
        sourceUrl: String,
        videoInfo: VideoInfo,
        ffmpegAvailable: Boolean
    ): DownloadRequestSpec? {
        val wmFormat = videoInfo.bestWatermarkedVideoFormat ?: return null
        return if (wmFormat.category == FormatCategory.VIDEO_ONLY) {
            if (!ffmpegAvailable) return null
            val container = if (wmFormat.ext.equals("webm", ignoreCase = true)) "webm" else "mp4"
            val pairedAudio = suggestBestAudioFormat(videoInfo, container) ?: return null
            DownloadRequestSpec(
                sourceUrl = sourceUrl,
                videoInfo = videoInfo,
                formatMode = DownloadFormatMode.VIDEO_AUDIO_PAIR,
                primaryFormat = wmFormat,
                pairedAudioFormat = pairedAudio,
                targetContainer = container,
                destination = MediaDestination.MOVIES
            )
        } else {
            DownloadRequestSpec(
                sourceUrl = sourceUrl,
                videoInfo = videoInfo,
                formatMode = DownloadFormatMode.PROGRESSIVE,
                primaryFormat = wmFormat,
                pairedAudioFormat = null,
                targetContainer = wmFormat.ext.lowercase().ifBlank { "mp4" },
                destination = MediaDestination.MOVIES
            )
        }
    }
}

@JsonClass(generateAdapter = true)
internal data class RawProgressDto(
    @Json(name = "task_id") val taskId: String? = null,
    @Json(name = "stage") val stage: String? = null,
    @Json(name = "stream_role") val streamRole: String? = null,
    @Json(name = "percent") val percent: Double? = null,
    @Json(name = "downloaded_bytes") val downloadedBytes: Long? = null,
    @Json(name = "total_bytes") val totalBytes: Long? = null,
    @Json(name = "speed_bps") val speedBps: Double? = null,
    @Json(name = "eta_seconds") val etaSeconds: Long? = null
)

@JsonClass(generateAdapter = true)
internal data class RawDownloadResultDto(
    @Json(name = "success") val success: Boolean? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "video_path") val videoPath: String? = null,
    @Json(name = "audio_path") val audioPath: String? = null,
    @Json(name = "single_path") val singlePath: String? = null,
    @Json(name = "detected_ext") val detectedExt: String? = null,
    @Json(name = "downloaded_bytes") val downloadedBytes: Long? = null,
    @Json(name = "total_bytes") val totalBytes: Long? = null,
    @Json(name = "can_resume") val canResume: Boolean? = null,
    @Json(name = "error_code") val errorCode: String? = null,
    @Json(name = "error") val error: String? = null
)

sealed class PythonDownloadOutcome {
    data class Downloaded(
        val singlePath: String?,
        val videoPath: String?,
        val audioPath: String?,
        val detectedExt: String?,
        val downloadedBytes: Long,
        val totalBytes: Long?
    ) : PythonDownloadOutcome()

    data class Paused(
        val downloadedBytes: Long,
        val totalBytes: Long?,
        val canResume: Boolean
    ) : PythonDownloadOutcome()

    data object Cancelled : PythonDownloadOutcome()

    data class Failed(
        val code: DownloadErrorCode,
        val detail: String?,
        val downloadedBytes: Long,
        val totalBytes: Long?,
        val canResume: Boolean
    ) : PythonDownloadOutcome()
}

object DownloadJsonParser {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val progressAdapter = moshi.adapter(RawProgressDto::class.java)
    private val resultAdapter = moshi.adapter(RawDownloadResultDto::class.java)

    fun parseProgress(json: String?): DownloadProgressUpdate? {
        if (json.isNullOrBlank()) return null
        val dto = try {
            progressAdapter.fromJson(json)
        } catch (_: Exception) {
            return null
        } ?: return null

        val taskId = dto.taskId?.takeIf { it.isNotBlank() } ?: return null
        val stage = when (dto.stage?.uppercase()) {
            "PREPARING" -> DownloadStatus.PREPARING
            "DOWNLOADING" -> DownloadStatus.DOWNLOADING
            "MERGING", "POST_PROCESSING" -> DownloadStatus.MERGING
            "COMPLETED" -> DownloadStatus.COMPLETED
            "PAUSED" -> DownloadStatus.PAUSED
            "CANCELLED" -> DownloadStatus.CANCELLED
            "FAILED" -> DownloadStatus.FAILED
            else -> DownloadStatus.DOWNLOADING
        }
        return DownloadProgressUpdate(
            taskId = taskId,
            stage = stage,
            streamRole = dto.streamRole ?: "single",
            percent = (dto.percent?.toFloat() ?: 0f).coerceIn(0f, 100f),
            downloadedBytes = (dto.downloadedBytes ?: 0L).coerceAtLeast(0L),
            totalBytes = dto.totalBytes?.takeIf { it > 0L },
            speedBytesPerSec = dto.speedBps?.takeIf { it > 0.0 },
            etaSeconds = dto.etaSeconds?.takeIf { it >= 0L }
        )
    }

    fun parseOutcome(json: String?): PythonDownloadOutcome {
        if (json.isNullOrBlank()) {
            return PythonDownloadOutcome.Failed(
                code = DownloadErrorCode.DOWNLOAD_FAILED,
                detail = "Empty download engine response",
                downloadedBytes = 0L,
                totalBytes = null,
                canResume = true
            )
        }
        val dto = try {
            resultAdapter.fromJson(json)
        } catch (_: Exception) {
            return PythonDownloadOutcome.Failed(
                code = DownloadErrorCode.DOWNLOAD_FAILED,
                detail = "Malformed download engine response",
                downloadedBytes = 0L,
                totalBytes = null,
                canResume = true
            )
        } ?: return PythonDownloadOutcome.Failed(
            code = DownloadErrorCode.DOWNLOAD_FAILED,
            detail = "Null download engine response",
            downloadedBytes = 0L,
            totalBytes = null,
            canResume = true
        )

        return when (dto.status?.uppercase()) {
            "DOWNLOADED" -> {
                if (dto.success == true &&
                    (!dto.singlePath.isNullOrBlank() ||
                        (!dto.videoPath.isNullOrBlank() && !dto.audioPath.isNullOrBlank()))
                ) {
                    PythonDownloadOutcome.Downloaded(
                        singlePath = dto.singlePath,
                        videoPath = dto.videoPath,
                        audioPath = dto.audioPath,
                        detectedExt = dto.detectedExt,
                        downloadedBytes = (dto.downloadedBytes ?: 0L).coerceAtLeast(0L),
                        totalBytes = dto.totalBytes?.takeIf { it > 0L }
                    )
                } else {
                    PythonDownloadOutcome.Failed(
                        code = DownloadErrorCode.DOWNLOAD_FAILED,
                        detail = dto.error ?: "Missing downloaded stream paths",
                        downloadedBytes = (dto.downloadedBytes ?: 0L).coerceAtLeast(0L),
                        totalBytes = dto.totalBytes?.takeIf { it > 0L },
                        canResume = false
                    )
                }
            }
            "PAUSED" -> PythonDownloadOutcome.Paused(
                downloadedBytes = (dto.downloadedBytes ?: 0L).coerceAtLeast(0L),
                totalBytes = dto.totalBytes?.takeIf { it > 0L },
                canResume = dto.canResume ?: true
            )
            "CANCELLED" -> PythonDownloadOutcome.Cancelled
            else -> PythonDownloadOutcome.Failed(
                code = mapErrorCode(dto.errorCode),
                detail = dto.error?.takeIf { it.isNotBlank() },
                downloadedBytes = (dto.downloadedBytes ?: 0L).coerceAtLeast(0L),
                totalBytes = dto.totalBytes?.takeIf { it > 0L },
                canResume = dto.canResume ?: false
            )
        }
    }

    private fun mapErrorCode(raw: String?): DownloadErrorCode = when (raw?.trim()?.uppercase()) {
        "INVALID_URL" -> DownloadErrorCode.INVALID_URL
        "UNSUPPORTED_URL" -> DownloadErrorCode.UNSUPPORTED_URL
        "NETWORK_INTERRUPTED" -> DownloadErrorCode.NETWORK_INTERRUPTED
        "SERVER_UNAVAILABLE" -> DownloadErrorCode.SERVER_UNAVAILABLE
        "HTTP_ERROR" -> DownloadErrorCode.HTTP_ERROR
        "RATE_LIMITED" -> DownloadErrorCode.RATE_LIMITED
        "EXPIRED_OR_FORBIDDEN_URL" -> DownloadErrorCode.EXPIRED_OR_FORBIDDEN_URL
        "VIDEO_UNAVAILABLE" -> DownloadErrorCode.VIDEO_UNAVAILABLE
        "UNSUPPORTED_FORMAT" -> DownloadErrorCode.UNSUPPORTED_FORMAT
        "INSUFFICIENT_STORAGE" -> DownloadErrorCode.INSUFFICIENT_STORAGE
        "JS_RUNTIME_UNAVAILABLE" -> DownloadErrorCode.JS_RUNTIME_UNAVAILABLE
        "YTDLP_INIT_ERROR" -> DownloadErrorCode.YTDLP_INIT_ERROR
        "PAUSED" -> DownloadErrorCode.PAUSED
        "CANCELLED" -> DownloadErrorCode.CANCELLED
        "RESTRICTED_ADULT_CONTENT" -> DownloadErrorCode.RESTRICTED_ADULT_CONTENT
        else -> DownloadErrorCode.DOWNLOAD_FAILED
    }
}
