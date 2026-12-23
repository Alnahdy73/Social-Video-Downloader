package com.smarttech.socialvideodownloader.downloader.engine

import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Pure-JVM retry policy with bounded exponential backoff and jitter.
 * Distinguishes transient network/server/rate-limit errors from permanent failures
 * (expired links, DRM/availability restrictions, invalid URLs, storage exhaustion, etc.).
 */
class RetryPolicy(
    val maxRetries: Int = DEFAULT_MAX_RETRIES,
    val baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
    val maxDelayMs: Long = DEFAULT_MAX_DELAY_MS,
    private val jitterFraction: Double = DEFAULT_JITTER_FRACTION,
    private val randomDouble: () -> Double = { Random.nextDouble() }
) {
    init {
        require(maxRetries >= 0) { "maxRetries must be non-negative" }
        require(baseDelayMs > 0L) { "baseDelayMs must be positive" }
        require(maxDelayMs >= baseDelayMs) { "maxDelayMs must be >= baseDelayMs" }
        require(jitterFraction in 0.0..0.5) { "jitterFraction must be within 0.0..0.5" }
    }

    fun isRetryable(code: DownloadErrorCode): Boolean = when (code) {
        DownloadErrorCode.NETWORK_INTERRUPTED,
        DownloadErrorCode.SERVER_UNAVAILABLE,
        DownloadErrorCode.RATE_LIMITED,
        DownloadErrorCode.TIMEOUT -> true

        DownloadErrorCode.INVALID_URL,
        DownloadErrorCode.UNSUPPORTED_URL,
        DownloadErrorCode.HTTP_ERROR,
        DownloadErrorCode.EXPIRED_OR_FORBIDDEN_URL,
        DownloadErrorCode.VIDEO_UNAVAILABLE,
        DownloadErrorCode.UNSUPPORTED_FORMAT,
        DownloadErrorCode.FFMPEG_UNAVAILABLE,
        DownloadErrorCode.FFMPEG_FAILED,
        DownloadErrorCode.INSUFFICIENT_STORAGE,
        DownloadErrorCode.STORAGE_WRITE_FAILED,
        DownloadErrorCode.JS_RUNTIME_UNAVAILABLE,
        DownloadErrorCode.YTDLP_INIT_ERROR,
        DownloadErrorCode.PYTHON_INIT_FAILURE,
        DownloadErrorCode.DUPLICATE_TASK,
        DownloadErrorCode.INVALID_FILENAME,
        DownloadErrorCode.PROCESS_INTERRUPTED,
        DownloadErrorCode.CANCELLED,
        DownloadErrorCode.PAUSED,
        DownloadErrorCode.DOWNLOAD_FAILED,
        DownloadErrorCode.RESTRICTED_ADULT_CONTENT -> false
    }

    fun shouldRetry(code: DownloadErrorCode, attemptIndex: Int): Boolean {
        if (attemptIndex < 0 || attemptIndex >= maxRetries) return false
        return isRetryable(code)
    }

    /**
     * Computes backoff delay for the given 0-based retry attempt.
     * Rate-limit (HTTP 429) responses use a 2x base multiplier to respect upstream throttling.
     */
    fun computeDelayMs(code: DownloadErrorCode, attemptIndex: Int): Long {
        val safeAttempt = attemptIndex.coerceAtLeast(0).coerceAtMost(10)
        val multiplier = if (code == DownloadErrorCode.RATE_LIMITED) 2.0 else 1.0
        val exponential = baseDelayMs * multiplier * 2.0.pow(safeAttempt.toDouble())
        val capped = min(exponential.toLong(), maxDelayMs).coerceAtLeast(baseDelayMs)

        if (jitterFraction <= 0.0) return capped
        val factor = 1.0 + ((randomDouble().coerceIn(0.0, 1.0) * 2.0 - 1.0) * jitterFraction)
        return (capped * factor).toLong().coerceIn(baseDelayMs / 2L, maxDelayMs)
    }

    companion object {
        const val DEFAULT_MAX_RETRIES = 3
        const val DEFAULT_BASE_DELAY_MS = 1_500L
        const val DEFAULT_MAX_DELAY_MS = 30_000L
        const val DEFAULT_JITTER_FRACTION = 0.2
    }
}
