package com.smarttech.socialvideodownloader.downloader.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.utils.FilenameSanitizer
import kotlin.math.roundToInt

class DownloadNotificationHelper(context: Context) {

    private val appContext = context.applicationContext
    private val manager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val activeChannel = NotificationChannel(
                CHANNEL_ACTIVE_ID,
                appContext.getString(R.string.notif_channel_active_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = appContext.getString(R.string.notif_channel_active_desc)
                setShowBadge(false)
            }
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETE_ID,
                appContext.getString(R.string.notif_channel_complete_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = appContext.getString(R.string.notif_channel_complete_desc)
            }
            manager.createNotificationChannel(activeChannel)
            manager.createNotificationChannel(completeChannel)
        }
    }

    fun buildIdleForegroundNotification(): Notification {
        return NotificationCompat.Builder(appContext, CHANNEL_ACTIVE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(appContext.getString(R.string.notif_preparing_title))
            .setContentText(appContext.getString(R.string.notif_preparing_text))
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()
    }

    fun buildActiveProgressNotification(activeTask: DownloadTask, queuedCount: Int): Notification {
        val percentInt = activeTask.progressPercent.roundToInt().coerceIn(0, 100)
        val stageText = when (activeTask.status) {
            DownloadStatus.PREPARING -> appContext.getString(R.string.status_preparing)
            DownloadStatus.MERGING -> appContext.getString(R.string.status_merging)
            else -> {
                val speed = FilenameSanitizer.formatSpeed(activeTask.speedBytesPerSec)
                val eta = FilenameSanitizer.formatEta(activeTask.etaSeconds)
                buildString {
                    append("$percentInt%")
                    if (speed != null) append(" · $speed")
                    if (eta != null) append(" · $eta")
                    if (queuedCount > 0) append(" (+$queuedCount)")
                }
            }
        }

        val pauseIntent = PendingIntent.getService(
            appContext,
            activeTask.taskId.hashCode() + 1,
            DownloadService.createActionIntent(
                appContext,
                DownloadService.ACTION_PAUSE_TASK,
                activeTask.taskId
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            appContext,
            activeTask.taskId.hashCode() + 2,
            DownloadService.createActionIntent(
                appContext,
                DownloadService.ACTION_CANCEL_TASK,
                activeTask.taskId
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val indeterminate = activeTask.status == DownloadStatus.PREPARING ||
            activeTask.status == DownloadStatus.MERGING ||
            activeTask.totalBytes == null

        return NotificationCompat.Builder(appContext, CHANNEL_ACTIVE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(activeTask.title)
            .setContentText(stageText)
            .setContentIntent(openAppIntent(openDownloadsTab = true))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percentInt, indeterminate)
            .addAction(0, appContext.getString(R.string.action_pause), pauseIntent)
            .addAction(0, appContext.getString(R.string.action_cancel), cancelIntent)
            .build()
    }

    fun updateActiveNotification(activeTask: DownloadTask, queuedCount: Int) {
        runCatching {
            manager.notify(
                FOREGROUND_NOTIFICATION_ID,
                buildActiveProgressNotification(activeTask, queuedCount)
            )
        }
    }

    fun showCompletedNotification(task: DownloadTask) {
        val notification = NotificationCompat.Builder(appContext, CHANNEL_COMPLETE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(appContext.getString(R.string.notif_completed_title))
            .setContentText(task.outputDisplayName ?: task.title)
            .setContentIntent(openAppIntent(openDownloadsTab = true))
            .setAutoCancel(true)
            .build()
        runCatching {
            manager.notify(task.taskId.hashCode().and(0x7FFFFFFF).coerceAtLeast(1000), notification)
        }
    }

    fun showFailedNotification(task: DownloadTask) {
        val notification = NotificationCompat.Builder(appContext, CHANNEL_COMPLETE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(appContext.getString(R.string.notif_failed_title))
            .setContentText(task.title)
            .setContentIntent(openAppIntent(openDownloadsTab = true))
            .setAutoCancel(true)
            .build()
        runCatching {
            manager.notify(task.taskId.hashCode().and(0x7FFFFFFF).coerceAtLeast(1000), notification)
        }
    }

    private fun openAppIntent(openDownloadsTab: Boolean = false): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DOWNLOADS_TAB, openDownloadsTab)
        }
        return PendingIntent.getActivity(
            appContext,
            if (openDownloadsTab) 202 else 201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ACTIVE_ID = "svd_downloads_active"
        const val CHANNEL_COMPLETE_ID = "svd_downloads_complete"
        const val FOREGROUND_NOTIFICATION_ID = 4101
        const val EXTRA_OPEN_DOWNLOADS_TAB = "extra_open_downloads_tab"
    }
}
