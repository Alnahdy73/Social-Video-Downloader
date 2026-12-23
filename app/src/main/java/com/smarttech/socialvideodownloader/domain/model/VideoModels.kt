package com.smarttech.socialvideodownloader.domain.model

enum class FormatCategory {
    VIDEO_AND_AUDIO,
    VIDEO_ONLY,
    AUDIO_ONLY,
    UNKNOWN
}

enum class ExtractionErrorCode {
    INVALID_URL,
    UNSUPPORTED_URL,
    NETWORK_UNAVAILABLE,
    EXTRACTION_TIMEOUT,
    CANCELLED,
    VIDEO_PRIVATE_OR_UNAVAILABLE,
    UNSUPPORTED_FORMAT,
    PYTHON_INIT_FAILURE,
    YTDLP_INIT_ERROR,
    EXTRACTION_FAILED,
    MISSING_METADATA,
    JS_RUNTIME_UNAVAILABLE,
    RATE_LIMITED,
    JSON_PARSE_ERROR,
    RESTRICTED_ADULT_CONTENT
}

enum class ExtractionWarning {
    JS_RUNTIME_UNAVAILABLE
}

data class VideoFormat(
    val formatId: String,
    val ext: String,
    val height: Int? = null,
    val width: Int? = null,
    val filesizeBytes: Long? = null,
    val isApproxFilesize: Boolean = false,
    val vcodec: String? = null,
    val acodec: String? = null,
    val formatNote: String? = null,
    val fps: Double? = null,
    val tbrKbps: Double? = null,
    val abrKbps: Double? = null,
    val vbrKbps: Double? = null,
    val asrHz: Int? = null,
    val protocol: String? = null
) {
    val hasVideo: Boolean
        get() = !vcodec.isNullOrBlank() && !vcodec.equals("none", ignoreCase = true)

    val hasAudio: Boolean
        get() = !acodec.isNullOrBlank() && !acodec.equals("none", ignoreCase = true)

    val category: FormatCategory
        get() = when {
            hasVideo && hasAudio -> FormatCategory.VIDEO_AND_AUDIO
            hasVideo && !hasAudio -> FormatCategory.VIDEO_ONLY
            !hasVideo && hasAudio -> FormatCategory.AUDIO_ONLY
            else -> FormatCategory.UNKNOWN
        }

    val requiresAudioMerge: Boolean
        get() = category == FormatCategory.VIDEO_ONLY

    val isWatermarked: Boolean
        get() {
            val combined = "$formatId ${formatNote.orEmpty()}".lowercase()
            if (combined.contains("no watermark") ||
                combined.contains("no_watermark") ||
                combined.contains("nowatermark") ||
                combined.contains("no-watermark") ||
                combined.contains("unwatermarked") ||
                combined.contains("without watermark") ||
                combined.contains("nowm")
            ) {
                return false
            }
            return combined.contains("watermark") || WATERMARK_TOKEN_REGEX.containsMatchIn(combined)
        }

    companion object {
        private val WATERMARK_TOKEN_REGEX = Regex("(?<![a-z0-9])wm(?![a-z0-9])")
    }
}

data class EngineStatus(
    val pythonVersion: String? = null,
    val ytDlpAvailable: Boolean = false,
    val ytDlpVersion: String? = null,
    val ytDlpInitError: String? = null,
    val ejsAvailable: Boolean = false,
    val certifiAvailable: Boolean = false,
    val jsRuntimeAvailable: Boolean = false,
    val jsRuntimeName: String? = null
)

data class VideoInfo(
    val title: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val uploader: String?,
    val extractor: String,
    val formats: List<VideoFormat>,
    val warnings: List<ExtractionWarning> = emptyList(),
    val engineStatus: EngineStatus = EngineStatus(),
    val ageLimit: Int? = null,
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val description: String? = null
) {
    val videoWithAudioFormats: List<VideoFormat>
        get() = formats
            .filter { it.category == FormatCategory.VIDEO_AND_AUDIO }
            .sortedWith(
                compareByDescending<VideoFormat> { it.height ?: -1 }
                    .thenByDescending { it.tbrKbps ?: -1.0 }
                    .thenByDescending { it.filesizeBytes ?: -1L }
            )

    val videoOnlyFormats: List<VideoFormat>
        get() = formats
            .filter { it.category == FormatCategory.VIDEO_ONLY }
            .sortedWith(
                compareByDescending<VideoFormat> { it.height ?: -1 }
                    .thenByDescending { it.fps ?: -1.0 }
                    .thenByDescending { it.vbrKbps ?: it.tbrKbps ?: -1.0 }
            )

    val audioOnlyFormats: List<VideoFormat>
        get() = formats
            .filter { it.category == FormatCategory.AUDIO_ONLY }
            .sortedWith(
                compareByDescending<VideoFormat> { it.abrKbps ?: it.tbrKbps ?: -1.0 }
                    .thenByDescending { it.asrHz ?: -1 }
            )

    val bestWatermarkedVideoFormat: VideoFormat?
        get() = (videoWithAudioFormats + videoOnlyFormats)
            .filter { it.isWatermarked }
            .maxWithOrNull(
                compareBy<VideoFormat> { it.category == FormatCategory.VIDEO_AND_AUDIO }
                    .thenBy { it.height ?: -1 }
                    .thenBy { it.tbrKbps ?: -1.0 }
                    .thenBy { it.filesizeBytes ?: -1L }
            )

    val bestCleanProgressiveVideoFormat: VideoFormat?
        get() = videoWithAudioFormats.firstOrNull { !it.isWatermarked }
            ?: videoWithAudioFormats.firstOrNull()

    val bestAudioFormat: VideoFormat?
        get() = audioOnlyFormats.firstOrNull()
}

/**
 * Represents a user's selected format plan.
 * Designed so Phase 2 can hand either a single progressive stream or a
 * video-only + audio-only pair directly to the FFmpeg muxer.
 */
sealed class FormatSelection {
    data class ProgressiveVideo(val video: VideoFormat) : FormatSelection()
    data class VideoWithAudioPair(
        val video: VideoFormat,
        val audio: VideoFormat?
    ) : FormatSelection()
    data class AudioOnly(val audio: VideoFormat) : FormatSelection()
}

sealed class ExtractionResult {
    data class Success(val videoInfo: VideoInfo) : ExtractionResult()
    data class Error(
        val code: ExtractionErrorCode,
        val technicalDetail: String? = null,
        val retryable: Boolean = false,
        val jsRuntimeAvailable: Boolean = false,
        val jsRuntimeName: String? = null
    ) : ExtractionResult()
}
