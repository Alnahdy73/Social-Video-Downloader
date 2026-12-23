package com.smarttech.socialvideodownloader.python

import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.domain.model.ExtractionWarning
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.utils.ContentSafetyFilter
import com.smarttech.socialvideodownloader.utils.ContentSafetyResult
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@JsonClass(generateAdapter = true)
internal data class RawFormatDto(
    @Json(name = "format_id") val formatId: String? = null,
    @Json(name = "ext") val ext: String? = null,
    @Json(name = "height") val height: Int? = null,
    @Json(name = "width") val width: Int? = null,
    @Json(name = "filesize") val filesize: Long? = null,
    @Json(name = "is_approx_filesize") val isApproxFilesize: Boolean? = null,
    @Json(name = "vcodec") val vcodec: String? = null,
    @Json(name = "acodec") val acodec: String? = null,
    @Json(name = "format_note") val formatNote: String? = null,
    @Json(name = "fps") val fps: Double? = null,
    @Json(name = "tbr") val tbr: Double? = null,
    @Json(name = "abr") val abr: Double? = null,
    @Json(name = "vbr") val vbr: Double? = null,
    @Json(name = "asr") val asr: Int? = null,
    @Json(name = "protocol") val protocol: String? = null
)

@JsonClass(generateAdapter = true)
internal data class RawEngineDto(
    @Json(name = "python_version") val pythonVersion: String? = null,
    @Json(name = "yt_dlp_available") val ytDlpAvailable: Boolean? = null,
    @Json(name = "yt_dlp_version") val ytDlpVersion: String? = null,
    @Json(name = "yt_dlp_init_error") val ytDlpInitError: String? = null,
    @Json(name = "ejs_available") val ejsAvailable: Boolean? = null,
    @Json(name = "certifi_available") val certifiAvailable: Boolean? = null,
    @Json(name = "js_runtime_available") val jsRuntimeAvailable: Boolean? = null,
    @Json(name = "js_runtime") val jsRuntime: String? = null
)

@JsonClass(generateAdapter = true)
internal data class RawExtractionResponseDto(
    @Json(name = "success") val success: Boolean? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "thumbnail") val thumbnail: String? = null,
    @Json(name = "duration") val duration: Long? = null,
    @Json(name = "uploader") val uploader: String? = null,
    @Json(name = "extractor") val extractor: String? = null,
    @Json(name = "age_limit") val ageLimit: Int? = null,
    @Json(name = "categories") val categories: List<String>? = null,
    @Json(name = "tags") val tags: List<String>? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "formats") val formats: List<RawFormatDto>? = null,
    @Json(name = "warnings") val warnings: List<String>? = null,
    @Json(name = "engine") val engine: RawEngineDto? = null,
    @Json(name = "error_code") val errorCode: String? = null,
    @Json(name = "error") val error: String? = null,
    @Json(name = "retryable") val retryable: Boolean? = null
)

/**
 * Safely parses JSON returned from downloader_engine.py into typed domain models.
 * Pure Kotlin/JVM (no Android SDK dependency) so it is fully covered by unit tests.
 */
object ExtractionJsonParser {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val responseAdapter = moshi.adapter(RawExtractionResponseDto::class.java)
    private val engineStatusAdapter = moshi.adapter(RawEngineDto::class.java)

    fun parseExtractionResponse(jsonString: String?): ExtractionResult {
        if (jsonString.isNullOrBlank()) {
            return ExtractionResult.Error(
                code = ExtractionErrorCode.JSON_PARSE_ERROR,
                technicalDetail = "Empty response from Python engine"
            )
        }

        val dto = try {
            responseAdapter.fromJson(jsonString)
        } catch (_: Exception) {
            return ExtractionResult.Error(
                code = ExtractionErrorCode.JSON_PARSE_ERROR,
                technicalDetail = "Malformed JSON response from Python engine"
            )
        } ?: return ExtractionResult.Error(
            code = ExtractionErrorCode.JSON_PARSE_ERROR,
            technicalDetail = "Null JSON payload from Python engine"
        )

        if (dto.success != true) {
            val mappedCode = mapErrorCode(dto.errorCode)
            return ExtractionResult.Error(
                code = mappedCode,
                technicalDetail = dto.error?.takeIf { it.isNotBlank() },
                retryable = dto.retryable ?: false,
                jsRuntimeAvailable = dto.engine?.jsRuntimeAvailable ?: false,
                jsRuntimeName = dto.engine?.jsRuntime
            )
        }

        val parsedFormats = dto.formats
            .orEmpty()
            .mapNotNull { it.toDomainFormatOrNull() }

        val title = dto.title?.trim().orEmpty()
        if (title.isEmpty() && parsedFormats.isEmpty()) {
            return ExtractionResult.Error(
                code = ExtractionErrorCode.MISSING_METADATA,
                technicalDetail = "Missing title and formats"
            )
        }

        if (parsedFormats.isEmpty()) {
            return ExtractionResult.Error(
                code = ExtractionErrorCode.UNSUPPORTED_FORMAT,
                technicalDetail = "No supported media formats found",
                jsRuntimeAvailable = dto.engine?.jsRuntimeAvailable ?: false,
                jsRuntimeName = dto.engine?.jsRuntime
            )
        }

        val warnings = dto.warnings
            .orEmpty()
            .mapNotNull { raw ->
                when (raw.uppercase()) {
                    "JS_RUNTIME_UNAVAILABLE" -> ExtractionWarning.JS_RUNTIME_UNAVAILABLE
                    else -> null
                }
            }

        val safeThumbnail = dto.thumbnail?.trim()?.takeIf {
            it.startsWith("https://", ignoreCase = true) ||
                it.startsWith("http://", ignoreCase = true)
        }

        val videoInfo = VideoInfo(
            title = title.ifEmpty { "Untitled Video" },
            thumbnailUrl = safeThumbnail,
            durationSeconds = dto.duration?.takeIf { it >= 0L },
            uploader = dto.uploader?.trim()?.takeIf { it.isNotEmpty() },
            extractor = dto.extractor?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown",
            formats = parsedFormats,
            warnings = warnings,
            engineStatus = dto.engine?.toDomain() ?: EngineStatus(),
            ageLimit = dto.ageLimit?.takeIf { it >= 0 },
            categories = dto.categories.orEmpty().mapNotNull { it.trim().takeIf(String::isNotEmpty) },
            tags = dto.tags.orEmpty().mapNotNull { it.trim().takeIf(String::isNotEmpty) },
            description = dto.description?.trim()?.takeIf { it.isNotEmpty() }
        )

        val safetyCheck = ContentSafetyFilter.inspect(videoInfo)
        if (safetyCheck is ContentSafetyResult.Blocked) {
            return ExtractionResult.Error(
                code = ExtractionErrorCode.RESTRICTED_ADULT_CONTENT,
                technicalDetail = "Blocked adult or sexually explicit content (${safetyCheck.reason.name}).",
                retryable = false,
                jsRuntimeAvailable = dto.engine?.jsRuntimeAvailable ?: false,
                jsRuntimeName = dto.engine?.jsRuntime
            )
        }

        return ExtractionResult.Success(videoInfo)
    }

    fun parseEngineStatus(jsonString: String?): EngineStatus {
        if (jsonString.isNullOrBlank()) return EngineStatus()
        val dto = try {
            engineStatusAdapter.fromJson(jsonString)
        } catch (_: Exception) {
            return EngineStatus()
        } ?: return EngineStatus()
        return dto.toDomain()
    }

    private fun RawFormatDto.toDomainFormatOrNull(): VideoFormat? {
        val safeId = formatId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val safeExt = ext?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanVCodec = vcodec?.trim()?.takeIf { it.isNotEmpty() && !it.equals("none", ignoreCase = true) }
        val cleanACodec = acodec?.trim()?.takeIf { it.isNotEmpty() && !it.equals("none", ignoreCase = true) }

        return VideoFormat(
            formatId = safeId,
            ext = safeExt,
            height = height?.takeIf { it > 0 },
            width = width?.takeIf { it > 0 },
            filesizeBytes = filesize?.takeIf { it > 0L },
            isApproxFilesize = isApproxFilesize ?: false,
            vcodec = cleanVCodec,
            acodec = cleanACodec,
            formatNote = formatNote?.trim()?.takeIf { it.isNotEmpty() },
            fps = fps?.takeIf { it > 0.0 },
            tbrKbps = tbr?.takeIf { it > 0.0 },
            abrKbps = abr?.takeIf { it > 0.0 },
            vbrKbps = vbr?.takeIf { it > 0.0 },
            asrHz = asr?.takeIf { it > 0 },
            protocol = protocol?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private fun RawEngineDto.toDomain(): EngineStatus = EngineStatus(
        pythonVersion = pythonVersion,
        ytDlpAvailable = ytDlpAvailable ?: false,
        ytDlpVersion = ytDlpVersion,
        ytDlpInitError = ytDlpInitError,
        ejsAvailable = ejsAvailable ?: false,
        certifiAvailable = certifiAvailable ?: false,
        jsRuntimeAvailable = jsRuntimeAvailable ?: false,
        jsRuntimeName = jsRuntime
    )

    private fun mapErrorCode(rawCode: String?): ExtractionErrorCode {
        return when (rawCode?.trim()?.uppercase()) {
            "INVALID_URL" -> ExtractionErrorCode.INVALID_URL
            "UNSUPPORTED_URL" -> ExtractionErrorCode.UNSUPPORTED_URL
            "NETWORK_UNAVAILABLE" -> ExtractionErrorCode.NETWORK_UNAVAILABLE
            "EXTRACTION_TIMEOUT" -> ExtractionErrorCode.EXTRACTION_TIMEOUT
            "CANCELLED" -> ExtractionErrorCode.CANCELLED
            "VIDEO_PRIVATE_OR_UNAVAILABLE" -> ExtractionErrorCode.VIDEO_PRIVATE_OR_UNAVAILABLE
            "UNSUPPORTED_FORMAT" -> ExtractionErrorCode.UNSUPPORTED_FORMAT
            "PYTHON_INIT_FAILURE" -> ExtractionErrorCode.PYTHON_INIT_FAILURE
            "YTDLP_INIT_ERROR" -> ExtractionErrorCode.YTDLP_INIT_ERROR
            "MISSING_METADATA" -> ExtractionErrorCode.MISSING_METADATA
            "JS_RUNTIME_UNAVAILABLE" -> ExtractionErrorCode.JS_RUNTIME_UNAVAILABLE
            "RATE_LIMITED" -> ExtractionErrorCode.RATE_LIMITED
            "RESTRICTED_ADULT_CONTENT" -> ExtractionErrorCode.RESTRICTED_ADULT_CONTENT
            else -> ExtractionErrorCode.EXTRACTION_FAILED
        }
    }
}
