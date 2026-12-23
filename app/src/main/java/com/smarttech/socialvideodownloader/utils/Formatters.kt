package com.smarttech.socialvideodownloader.utils

import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import java.util.Locale

/**
 * Pure formatting helpers for metadata display.
 * Never fabricates missing durations, resolutions, or file sizes.
 */
object MetadataFormatters {

    fun formatDuration(durationSeconds: Long?): String? {
        if (durationSeconds == null || durationSeconds < 0L) return null
        val hours = durationSeconds / 3600L
        val minutes = (durationSeconds % 3600L) / 60L
        val seconds = durationSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long?): String? {
        if (bytes == null || bytes <= 0L) return null
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatResolution(format: VideoFormat): String? {
        val h = format.height
        val w = format.width
        return when {
            h != null && h > 0 && w != null && w > 0 -> "${h}p ($w×$h)"
            h != null && h > 0 -> "${h}p"
            w != null && w > 0 -> "${w}w"
            !format.formatNote.isNullOrBlank() -> format.formatNote
            else -> null
        }
    }

    fun formatShortResolution(format: VideoFormat): String? {
        val h = format.height
        return when {
            h != null && h > 0 -> "${h}p"
            !format.formatNote.isNullOrBlank() -> format.formatNote
            else -> null
        }
    }

    fun formatBitrate(kbps: Double?): String? {
        if (kbps == null || kbps <= 0.0) return null
        return if (kbps >= 1000.0) {
            String.format(Locale.US, "%.1f Mbps", kbps / 1000.0)
        } else {
            String.format(Locale.US, "%.0f kbps", kbps)
        }
    }

    fun shortCodecName(codec: String?): String? {
        if (codec.isNullOrBlank() || codec.equals("none", ignoreCase = true)) return null
        val base = codec.substringBefore('.').lowercase(Locale.US)
        return when (base) {
            "avc1", "h264" -> "H.264"
            "hev1", "hvc1", "h265" -> "H.265"
            "av01" -> "AV1"
            "vp9", "vp09" -> "VP9"
            "vp8" -> "VP8"
            "mp4a" -> "AAC"
            "opus" -> "Opus"
            "vorbis" -> "Vorbis"
            "mp3" -> "MP3"
            "flac" -> "FLAC"
            "eac3" -> "E-AC-3"
            "ac3" -> "AC-3"
            else -> codec.uppercase(Locale.US).take(12)
        }
    }
}
