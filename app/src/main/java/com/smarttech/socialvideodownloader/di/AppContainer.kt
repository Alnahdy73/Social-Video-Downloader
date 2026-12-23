package com.smarttech.socialvideodownloader.di

import android.content.Context
import com.smarttech.socialvideodownloader.data.local.AppDatabase
import com.smarttech.socialvideodownloader.data.preferences.UserPreferencesRepository
import com.smarttech.socialvideodownloader.data.repository.DefaultVideoExtractionRepository
import com.smarttech.socialvideodownloader.data.repository.DownloadHistoryRepository
import com.smarttech.socialvideodownloader.data.repository.DownloadManagerRepository
import com.smarttech.socialvideodownloader.data.repository.DownloadRepository
import com.smarttech.socialvideodownloader.domain.repository.VideoExtractionRepository
import com.smarttech.socialvideodownloader.downloader.engine.DownloadEngine
import com.smarttech.socialvideodownloader.downloader.engine.RetryPolicy
import com.smarttech.socialvideodownloader.downloader.ffmpeg.FFmpegStreamMuxer
import com.smarttech.socialvideodownloader.downloader.service.DownloadNotificationHelper
import com.smarttech.socialvideodownloader.downloader.storage.MediaStorageManager
import com.smarttech.socialvideodownloader.python.PythonEngineManager
import com.smarttech.socialvideodownloader.utils.AndroidNetworkChecker
import com.smarttech.socialvideodownloader.utils.DiagnosticLogger
import com.smarttech.socialvideodownloader.utils.ExtractionCache
import com.smarttech.socialvideodownloader.utils.NetworkChecker

/**
 * Lightweight manual dependency container (constructor injection) across Phases 1–4.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val networkChecker: NetworkChecker by lazy { AndroidNetworkChecker(appContext) }
    val pythonEngineManager: PythonEngineManager by lazy { PythonEngineManager(appContext) }
    val userPreferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext)
    }

    val extractionCache: ExtractionCache by lazy { ExtractionCache() }
    val retryPolicy: RetryPolicy by lazy { RetryPolicy() }
    val diagnosticLogger: DiagnosticLogger by lazy { DiagnosticLogger(database.diagnosticDao()) }

    val ffmpegStreamMuxer: FFmpegStreamMuxer by lazy { FFmpegStreamMuxer() }
    val storageManager: MediaStorageManager by lazy { MediaStorageManager(appContext) }
    val notificationHelper: DownloadNotificationHelper by lazy {
        DownloadNotificationHelper(appContext)
    }

    val videoExtractionRepository: VideoExtractionRepository by lazy {
        DefaultVideoExtractionRepository(
            pythonEngineManager = pythonEngineManager,
            networkChecker = networkChecker,
            historyDao = database.downloadHistoryDao(),
            extractionCache = extractionCache,
            diagnosticLogger = diagnosticLogger
        )
    }

    val downloadHistoryRepository: DownloadHistoryRepository by lazy {
        DownloadHistoryRepository(database.downloadHistoryDao())
    }

    val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(
            downloadDao = database.downloadDao(),
            storageManager = storageManager
        )
    }

    val downloadEngine: DownloadEngine by lazy {
        DownloadEngine(
            pythonEngineManager = pythonEngineManager,
            ffmpegStreamMuxer = ffmpegStreamMuxer,
            storageManager = storageManager,
            networkChecker = networkChecker
        )
    }

    val downloadManagerRepository: DownloadManagerRepository by lazy {
        DownloadManagerRepository(
            context = appContext,
            taskDao = database.downloadTaskDao(),
            historyRepository = downloadHistoryRepository,
            downloadEngine = downloadEngine,
            storageManager = storageManager,
            preferencesRepository = userPreferencesRepository,
            notificationHelper = notificationHelper,
            libraryRepository = downloadRepository,
            retryPolicy = retryPolicy,
            networkChecker = networkChecker,
            diagnosticLogger = diagnosticLogger
        )
    }
}
