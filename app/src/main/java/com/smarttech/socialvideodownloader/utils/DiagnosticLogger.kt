package com.smarttech.socialvideodownloader.utils

import com.smarttech.socialvideodownloader.data.local.DiagnosticDao
import com.smarttech.socialvideodownloader.data.local.DiagnosticEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticLevel {
    INFO,
    WARN,
    ERROR
}

enum class DiagnosticCategory {
    EXTRACTION,
    DOWNLOAD,
    FFMPEG,
    RECOVERY,
    STORAGE,
    MEMORY
}

/**
 * Local-only structured diagnostic logger with strict sensitive-data redaction.
 * Zero network upload, zero third-party analytics/crash reporting.
 */
class DiagnosticLogger(
    private val dao: DiagnosticDao,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    fun observeRecent(limit: Int = DiagnosticDao.MAX_RETAINED_EVENTS): Flow<List<DiagnosticEntity>> =
        dao.observeRecent(limit)

    fun logAsync(
        level: DiagnosticLevel,
        category: DiagnosticCategory,
        code: String,
        message: String,
        rawUrl: String? = null
    ) {
        val entry = buildEntity(level, category, code, message, rawUrl)
        scope.launch {
            runCatching { dao.insertAndTrim(entry) }
        }
    }

    suspend fun logNow(
        level: DiagnosticLevel,
        category: DiagnosticCategory,
        code: String,
        message: String,
        rawUrl: String? = null
    ) {
        val entry = buildEntity(level, category, code, message, rawUrl)
        runCatching { dao.insertAndTrim(entry) }
    }

    suspend fun getRecent(limit: Int = DiagnosticDao.MAX_RETAINED_EVENTS): List<DiagnosticEntity> =
        runCatching { dao.getRecent(limit) }.getOrDefault(emptyList())

    suspend fun clearAll() {
        runCatching { dao.clearAll() }
    }

    fun buildEntity(
        level: DiagnosticLevel,
        category: DiagnosticCategory,
        code: String,
        message: String,
        rawUrl: String? = null
    ): DiagnosticEntity {
        val safeHost = rawUrl?.takeIf { it.isNotBlank() }?.let { UrlValidator.sanitizeForLog(it) }
        return DiagnosticEntity(
            timestampMs = clockMs(),
            level = level.name,
            category = category.name,
            code = code.trim().take(64).ifEmpty { "EVENT" },
            message = redactSensitiveText(message).take(MAX_MESSAGE_LENGTH),
            sanitizedHost = safeHost?.takeIf { it != "<empty>" && it != "<invalid>" }
        )
    }

    fun formatShareableReport(
        events: List<DiagnosticEntity>,
        appVersion: String,
        androidSdk: Int,
        primaryAbi: String
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("Social Video Downloader — Local Diagnostic Report")
        sb.appendLine("App Version: $appVersion")
        sb.appendLine("Android API: $androidSdk")
        sb.appendLine("Primary ABI: $primaryAbi")
        sb.appendLine("Events: ${events.size}")
        sb.appendLine("Note: Cookies, tokens, and URL query strings are automatically redacted.")
        sb.appendLine("---")
        events.forEach { e ->
            val ts = fmt.format(Date(e.timestampMs))
            val hostPart = e.sanitizedHost?.let { " [$it]" }.orEmpty()
            sb.appendLine("$ts [${e.level}] ${e.category}/${e.code}$hostPart: ${redactSensitiveText(e.message)}")
        }
        return sb.toString().trimEnd()
    }

    companion object {
        private const val MAX_MESSAGE_LENGTH = 280

        private val BEARER_SCHEME_REGEX = Regex(
            "(?i)(authorization\\s*[:=]\\s*bearer\\s+|bearer\\s+)[^\\s,;]+"
        )
        private val BEARER_OR_AUTH_REGEX = Regex(
            "(?i)(authorization|cookie|set-cookie|token|api[_-]?key|password|secret)\\s*[:=]\\s*[^\\s,;]+"
        )
        private val QUERY_SECRET_REGEX = Regex(
            "(?i)([?&](sig|signature|token|key|expires|expire|policy|cookie|auth|access_token|id_token)=)[^&\\s]+"
        )
        private val RAW_URL_QUERY_REGEX = Regex(
            "(https?://[^\\s?#/]+)(/[^\\s?#]*)?(\\?[^\\s#]*)?"
        )

        fun redactSensitiveText(input: String?): String {
            if (input.isNullOrBlank()) return ""
            var out = input.replace(Regex("[\\r\\n\\t]+"), " ").trim()
            out = BEARER_SCHEME_REGEX.replace(out) { "${it.groupValues[1]}[REDACTED]" }
            out = BEARER_OR_AUTH_REGEX.replace(out) { "${it.groupValues[1]}=[REDACTED]" }
            out = QUERY_SECRET_REGEX.replace(out) { "${it.groupValues[1]}[REDACTED]" }
            out = RAW_URL_QUERY_REGEX.replace(out) { match ->
                val origin = match.groupValues[1]
                val hasQuery = match.groupValues[3].isNotEmpty()
                if (hasQuery) "$origin/[REDACTED]" else origin
            }
            return out
        }
    }
}
