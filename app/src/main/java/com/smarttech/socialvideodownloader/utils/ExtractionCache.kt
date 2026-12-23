package com.smarttech.socialvideodownloader.utils

import com.smarttech.socialvideodownloader.domain.model.VideoInfo

/**
 * Thread-safe bounded LRU metadata cache with TTL expiration.
 * Avoids redundant Chaquopy / yt-dlp extraction calls for recently analyzed URLs
 * without keeping unbounded video metadata in memory.
 */
class ExtractionCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(ttlMs > 0L) { "ttlMs must be positive" }
    }

    private data class CacheEntry(
        val value: VideoInfo,
        val storedAtMs: Long
    )

    private val entries = object : LinkedHashMap<String, CacheEntry>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(normalizedUrl: String): VideoInfo? {
        val key = normalizedUrl.trim()
        val entry = entries[key] ?: return null
        if (clockMs() - entry.storedAtMs > ttlMs) {
            entries.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(normalizedUrl: String, value: VideoInfo) {
        val key = normalizedUrl.trim()
        if (key.isEmpty()) return
        entries[key] = CacheEntry(value = value, storedAtMs = clockMs())
    }

    @Synchronized
    fun remove(normalizedUrl: String) {
        entries.remove(normalizedUrl.trim())
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int = entries.size

    companion object {
        const val DEFAULT_MAX_ENTRIES = 20
        const val DEFAULT_TTL_MS = 5 * 60 * 1_000L // 5 minutes
    }
}
