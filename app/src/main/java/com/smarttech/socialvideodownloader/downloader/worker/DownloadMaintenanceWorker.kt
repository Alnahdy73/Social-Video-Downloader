package com.smarttech.socialvideodownloader.downloader.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smarttech.socialvideodownloader.SocialVideoDownloaderApp
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker for deferred, non-real-time maintenance tasks:
 * - Cleaning orphaned temporary partial download directories older than 24h
 *   for tasks that are no longer queued/active/paused.
 */
class DownloadMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val container = (applicationContext as SocialVideoDownloaderApp).container
            val retainedIds = container.database.downloadTaskDao().getRetainedTaskIds().toSet()
            container.storageManager.cleanupOrphanTempDirs(activeTaskIds = retainedIds)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "svd_temp_cleanup_maintenance"

        fun schedulePeriodicCleanup(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<DownloadMaintenanceWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            runCatching {
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
