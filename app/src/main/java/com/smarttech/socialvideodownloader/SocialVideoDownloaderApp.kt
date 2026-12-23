package com.smarttech.socialvideodownloader

import android.app.Application
import android.content.ComponentCallbacks2
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.smarttech.socialvideodownloader.di.AppContainer
import com.smarttech.socialvideodownloader.downloader.worker.DownloadMaintenanceWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class SocialVideoDownloaderApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // Recover any task left active when OS killed the previous process
        appScope.launch {
            runCatching { container.downloadManagerRepository.recoverInterruptedTasksOnStartup() }
        }
        // Schedule deferred WorkManager cleanup for stale orphaned temporary files
        DownloadMaintenanceWorker.schedulePeriodicCleanup(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "thumbnail_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L) // 64 MB cap for thumbnails only
                    .build()
            }
            .allowRgb565(true)
            .crossfade(true)
            .respectCacheHeaders(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            container.extractionCache.clear()
            container.ffmpegStreamMuxer.clearCachedStatus()
            runCatching { Coil.imageLoader(this).memoryCache?.clear() }
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            container.pythonEngineManager.trimMemoryAsync()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!::container.isInitialized) return
        container.extractionCache.clear()
        container.ffmpegStreamMuxer.clearCachedStatus()
        runCatching { Coil.imageLoader(this).memoryCache?.clear() }
        container.pythonEngineManager.trimMemoryAsync()
    }
}
