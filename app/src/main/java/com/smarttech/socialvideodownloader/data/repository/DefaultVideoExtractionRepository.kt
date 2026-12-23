package com.smarttech.socialvideodownloader.data.repository

import com.smarttech.socialvideodownloader.data.local.DownloadHistoryDao
import com.smarttech.socialvideodownloader.data.local.DownloadHistoryEntity
import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.domain.repository.VideoExtractionRepository
import com.smarttech.socialvideodownloader.python.PythonEngineManager
import com.smarttech.socialvideodownloader.utils.DiagnosticCategory
import com.smarttech.socialvideodownloader.utils.DiagnosticLevel
import com.smarttech.socialvideodownloader.utils.DiagnosticLogger
import com.smarttech.socialvideodownloader.utils.ExtractionCache
import com.smarttech.socialvideodownloader.utils.NetworkChecker
import com.smarttech.socialvideodownloader.utils.UrlValidationResult
import com.smarttech.socialvideodownloader.utils.UrlValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Default local-only extraction repository.
 * Validates URLs, deduplicates in-flight requests, caches recent metadata with a bounded TTL,
 * and checks connectivity before invoking the embedded Chaquopy yt-dlp engine.
 */
class DefaultVideoExtractionRepository(
    private val pythonEngineManager: PythonEngineManager,
    private val networkChecker: NetworkChecker,
    private val historyDao: DownloadHistoryDao,
    private val extractionCache: ExtractionCache = ExtractionCache(),
    private val diagnosticLogger: DiagnosticLogger? = null
) : VideoExtractionRepository {

    val recentHistory: Flow<List<DownloadHistoryEntity>> = historyDao.observeRecent(limit = 20)
    private val inFlightLocks = ConcurrentHashMap<String, Mutex>()

    override suspend fun extractVideoInfo(url: String): ExtractionResult {
        val validation = UrlValidator.validate(url)
        val normalizedUrl = when (validation) {
            is UrlValidationResult.Valid -> validation.normalizedUrl
            is UrlValidationResult.Invalid -> {
                diagnosticLogger?.logAsync(
                    level = DiagnosticLevel.WARN,
                    category = DiagnosticCategory.EXTRACTION,
                    code = ExtractionErrorCode.INVALID_URL.name,
                    message = "Rejected URL: ${validation.reason.name}"
                )
                return ExtractionResult.Error(
                    code = ExtractionErrorCode.INVALID_URL,
                    technicalDetail = validation.reason.name,
                    retryable = false
                )
            }
        }

        // Fast path: serve fresh cached metadata without re-invoking Python/yt-dlp
        extractionCache.get(normalizedUrl)?.let { cached ->
            return ExtractionResult.Success(cached)
        }

        if (!networkChecker.isNetworkAvailable()) {
            return ExtractionResult.Error(
                code = ExtractionErrorCode.NETWORK_UNAVAILABLE,
                retryable = true
            )
        }

        val urlLock = inFlightLocks.computeIfAbsent(normalizedUrl) { Mutex() }
        return try {
            urlLock.withLock {
                // Re-check cache in case a concurrent request for the same URL just finished
                extractionCache.get(normalizedUrl)?.let { cached ->
                    return@withLock ExtractionResult.Success(cached)
                }

                val result = pythonEngineManager.extractVideoInfo(normalizedUrl)
                when (result) {
                    is ExtractionResult.Success -> {
                        val info = result.videoInfo
                        extractionCache.put(normalizedUrl, info)
                        runCatching {
                            historyDao.insert(
                                DownloadHistoryEntity(
                                    sanitizedSourceUrl = UrlValidator.sanitizeForLog(normalizedUrl),
                                    title = info.title,
                                    extractor = info.extractor,
                                    thumbnailUrl = info.thumbnailUrl,
                                    durationSeconds = info.durationSeconds,
                                    selectedFormatId = null,
                                    selectedExt = null,
                                    localOutputPath = null,
                                    status = STATUS_ANALYZED
                                )
                            )
                        }
                    }
                    is ExtractionResult.Error -> {
                        val level = if (result.code == ExtractionErrorCode.CANCELLED) {
                            DiagnosticLevel.INFO
                        } else {
                            DiagnosticLevel.ERROR
                        }
                        diagnosticLogger?.logAsync(
                            level = level,
                            category = DiagnosticCategory.EXTRACTION,
                            code = result.code.name,
                            message = result.technicalDetail ?: "Extraction error",
                            rawUrl = normalizedUrl
                        )
                    }
                }
                result
            }
        } finally {
            if (!urlLock.isLocked) {
                inFlightLocks.remove(normalizedUrl, urlLock)
            }
        }
    }

    fun clearCache() {
        extractionCache.clear()
    }

    override suspend fun getEngineStatus(): EngineStatus = pythonEngineManager.getEngineStatus()

    companion object {
        const val STATUS_ANALYZED = "ANALYZED"
    }
}
