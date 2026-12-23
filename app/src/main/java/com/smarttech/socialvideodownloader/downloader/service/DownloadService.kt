package com.smarttech.socialvideodownloader.downloader.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.smarttech.socialvideodownloader.SocialVideoDownloaderApp
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground Service keeping active local downloads alive when the app moves to background.
 *
 * Compliant with Android 14+ (foregroundServiceType="dataSync") and Android 15+/16+
 * (implements onTimeout to gracefully pause active transfers and stopSelf() before system kill).
 */
class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var notificationHelper: DownloadNotificationHelper

    private val repository by lazy {
        (application as SocialVideoDownloaderApp).container.downloadManagerRepository
    }

    override fun onCreate() {
        super.onCreate()
        notificationHelper = DownloadNotificationHelper(this)
        enterForegroundSafely()
        observeQueueForNotificationsAndStop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_TASK -> {
                intent.getStringExtra(EXTRA_TASK_ID)?.let { taskId ->
                    serviceScope.launch { repository.pauseTask(taskId) }
                }
            }
            ACTION_CANCEL_TASK -> {
                intent.getStringExtra(EXTRA_TASK_ID)?.let { taskId ->
                    serviceScope.launch { repository.cancelTask(taskId) }
                }
            }
            ACTION_START_QUEUE, null -> {
                repository.triggerQueueProcessing()
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Required for Android 15+ (API 35+) dataSync 6-hour rolling quota enforcement.
     * Gracefully pauses active downloads so partial .part files are preserved and stops promptly.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        serviceScope.launch {
            runCatching { repository.pauseAllActiveForSystemTimeout() }
            stopSelfSafely()
        }
    }

    private fun enterForegroundSafely() {
        val initial = notificationHelper.buildIdleForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                DownloadNotificationHelper.FOREGROUND_NOTIFICATION_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(DownloadNotificationHelper.FOREGROUND_NOTIFICATION_ID, initial)
        }
    }

    private fun observeQueueForNotificationsAndStop() {
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            var sawWork = false
            repository.tasksFlow.collectLatest { tasks ->
                val active = tasks.firstOrNull { it.status.isActive }
                val queuedCount = tasks.count { it.status == DownloadStatus.QUEUED }

                if (active != null) {
                    sawWork = true
                    acquireWakeLockIfNeeded()
                    notificationHelper.updateActiveNotification(active, queuedCount)
                } else if (queuedCount > 0) {
                    sawWork = true
                    releaseWakeLock()
                    repository.triggerQueueProcessing()
                } else if (sawWork || !repository.hasRunningWorkers()) {
                    releaseWakeLock()
                    stopSelfSafely()
                } else {
                    releaseWakeLock()
                }
            }
        }
    }

    private fun acquireWakeLockIfNeeded() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = wakeLock ?: pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "SocialVideoDownloader::DownloadWakeLock"
            ).apply {
                setReferenceCounted(false)
            }.also { wakeLock = it }
            // Bounded safety timeout (30 min max per active transfer session)
            wl.acquire(30L * 60L * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        }
        wakeLock = null
    }

    private fun stopSelfSafely() {
        releaseWakeLock()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_QUEUE = "com.smarttech.socialvideodownloader.action.START_QUEUE"
        const val ACTION_PAUSE_TASK = "com.smarttech.socialvideodownloader.action.PAUSE_TASK"
        const val ACTION_CANCEL_TASK = "com.smarttech.socialvideodownloader.action.CANCEL_TASK"
        const val EXTRA_TASK_ID = "extra_task_id"

        fun startQueue(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_QUEUE
            }
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun createActionIntent(context: Context, action: String, taskId: String): Intent {
            return Intent(context, DownloadService::class.java).apply {
                this.action = action
                putExtra(EXTRA_TASK_ID, taskId)
            }
        }
    }
}
