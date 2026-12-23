package com.smarttech.socialvideodownloader.utils

import com.smarttech.socialvideodownloader.domain.model.LibraryFilter
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.LibrarySort
import com.smarttech.socialvideodownloader.domain.model.MediaType
import com.smarttech.socialvideodownloader.domain.model.StorageStats
import java.util.Locale

/**
 * Pure-JVM local search, filter, sort, and storage stats helpers.
 * Supports Arabic diacritic/letter normalization and case-insensitive English search.
 */
object MediaSearchMatcher {
    private val ARABIC_DIACRITICS = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val WHITESPACE = Regex("\\s+")

    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""
        return input
            .replace(ARABIC_DIACRITICS, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
            .lowercase(Locale.ROOT)
            .replace(WHITESPACE, " ")
            .trim()
    }

    fun matches(item: LibraryMediaItem, rawQuery: String): Boolean {
        val needle = normalize(rawQuery)
        if (needle.isEmpty()) return true
        val haystack = listOfNotNull(
            item.title,
            item.fileName,
            item.platformName,
            item.fileExtension,
            item.fileExtension.trimStart('.')
        )
        return haystack.any { field -> normalize(field).contains(needle) }
    }

    fun filterAndSort(
        items: List<LibraryMediaItem>,
        filter: LibraryFilter,
        sort: LibrarySort,
        query: String
    ): List<LibraryMediaItem> {
        val filtered = items.asSequence()
            .filter { item ->
                when (filter) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.VIDEOS -> item.mediaType == MediaType.VIDEO
                    LibraryFilter.AUDIO -> item.mediaType == MediaType.AUDIO
                    LibraryFilter.COMPLETED -> item.isCompleted
                    LibraryFilter.FAILED -> !item.isCompleted
                    LibraryFilter.FAVORITES -> item.isFavorite
                }
            }
            .filter { item -> matches(item, query) }
            .toList()

        return when (sort) {
            LibrarySort.NEWEST -> filtered.sortedWith(
                compareByDescending<LibraryMediaItem> { it.downloadDate }.thenByDescending { it.id }
            )
            LibrarySort.OLDEST -> filtered.sortedWith(
                compareBy<LibraryMediaItem> { it.downloadDate }.thenBy { it.id }
            )
            LibrarySort.LARGEST -> filtered.sortedWith(
                compareByDescending<LibraryMediaItem> { it.fileSize ?: -1L }.thenByDescending { it.downloadDate }
            )
            LibrarySort.SMALLEST -> filtered.sortedWith(
                compareBy<LibraryMediaItem> { it.fileSize ?: Long.MAX_VALUE }.thenByDescending { it.downloadDate }
            )
            LibrarySort.ALPHABETICAL -> filtered.sortedBy { normalize(it.title) }
        }
    }

    fun computeStorageStats(items: List<LibraryMediaItem>, topLargestLimit: Int = 10): StorageStats {
        val completed = items.filter { it.isCompleted }
        val failedCount = items.count { !it.isCompleted }
        val missingCount = completed.count { it.isMissing }
        val presentCompleted = completed.filter { !it.isMissing }

        val videoCount = presentCompleted.count { it.mediaType == MediaType.VIDEO }
        val audioCount = presentCompleted.count { it.mediaType == MediaType.AUDIO }
        val totalBytes = presentCompleted.sumOf { (it.fileSize ?: 0L).coerceAtLeast(0L) }
        val largest = presentCompleted
            .filter { (it.fileSize ?: 0L) > 0L }
            .sortedByDescending { it.fileSize ?: 0L }
            .take(topLargestLimit)

        return StorageStats(
            totalFiles = presentCompleted.size,
            videoCount = videoCount,
            audioCount = audioCount,
            failedCount = failedCount,
            missingCount = missingCount,
            totalStorageBytes = totalBytes,
            largestFiles = largest
        )
    }

    fun isPlaybackSupportedExtension(ext: String?): Boolean {
        val normalized = ext?.trim()?.lowercase(Locale.ROOT)?.trimStart('.').orEmpty()
        return normalized in SUPPORTED_PLAYBACK_EXTENSIONS
    }

    val SUPPORTED_PLAYBACK_EXTENSIONS = setOf(
        "mp4", "m4v", "webm", "mkv", "mov",
        "m4a", "mp3", "aac", "ogg", "oga", "opus", "wav", "flac"
    )
}
