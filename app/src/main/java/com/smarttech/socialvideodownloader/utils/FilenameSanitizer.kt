package com.smarttech.socialvideodownloader.utils

import java.util.Locale

/**
 * Pure-JVM filename sanitizer and collision resolver.
 * Prevents path traversal, illegal filesystem chars, RTL override spoofing, and overly long names.
 */
object FilenameSanitizer {
    private const val MAX_BASE_LENGTH = 80
    private val ILLEGAL_CHARS_REGEX = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F\\u007F\\u202A-\\u202E\\u2066-\\u2069]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val RESERVED_NAMES = setOf(
        "con", "prn", "aux", "nul",
        "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
        "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9"
    )

    fun sanitizeBaseName(rawTitle: String?, fallbackPrefix: String = "video"): String {
        val candidate = rawTitle.orEmpty()
            .replace("..", " ")
            .replace(ILLEGAL_CHARS_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .trim('.')
            .take(MAX_BASE_LENGTH)
            .trim()

        if (candidate.isEmpty()) return fallbackPrefix
        return if (candidate.lowercase(Locale.US) in RESERVED_NAMES) {
            "${fallbackPrefix}_$candidate"
        } else {
            candidate
        }
    }

    fun buildFileName(
        rawTitle: String?,
        extension: String,
        qualityTag: String? = null,
        fallbackPrefix: String = "video"
    ): String {
        val cleanExt = extension.trim().lowercase(Locale.US).trimStart('.')
            .filter { it.isLetterOrDigit() }
            .ifEmpty { "mp4" }
        val base = sanitizeBaseName(rawTitle, fallbackPrefix)
        val cleanTag = qualityTag?.trim()
            ?.replace(ILLEGAL_CHARS_REGEX, "")
            ?.replace(MULTI_SPACE_REGEX, "_")
            ?.take(16)
            ?.takeIf { it.isNotEmpty() }

        val fullBase = if (cleanTag != null) "${base}_$cleanTag" else base
        return "$fullBase.$cleanExt"
    }

    fun resolveUniqueName(desiredFileName: String, existingNames: Set<String>): String {
        val lowerExisting = existingNames.map { it.lowercase(Locale.US) }.toSet()
        if (desiredFileName.lowercase(Locale.US) !in lowerExisting) {
            return desiredFileName
        }
        val dotIndex = desiredFileName.lastIndexOf('.')
        val base = if (dotIndex > 0) desiredFileName.substring(0, dotIndex) else desiredFileName
        val ext = if (dotIndex > 0) desiredFileName.substring(dotIndex) else ""

        var counter = 1
        while (counter <= 999) {
            val candidate = "$base ($counter)$ext"
            if (candidate.lowercase(Locale.US) !in lowerExisting) {
                return candidate
            }
            counter++
        }
        return "${base}_${System.currentTimeMillis()}$ext"
    }

    fun mimeTypeForExtension(extension: String): String {
        return when (extension.trim().lowercase(Locale.US).trimStart('.')) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "opus" -> "audio/opus"
            "ogg", "oga" -> "audio/ogg"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            else -> "application/octet-stream"
        }
    }

    fun formatSpeed(bytesPerSec: Double?): String? {
        if (bytesPerSec == null || bytesPerSec <= 0.0 || bytesPerSec.isNaN()) return null
        val formatted = MetadataFormatters.formatFileSize(bytesPerSec.toLong()) ?: return null
        return "$formatted/s"
    }

    fun formatEta(etaSeconds: Long?): String? {
        if (etaSeconds == null || etaSeconds < 0L) return null
        return MetadataFormatters.formatDuration(etaSeconds)
    }
}
