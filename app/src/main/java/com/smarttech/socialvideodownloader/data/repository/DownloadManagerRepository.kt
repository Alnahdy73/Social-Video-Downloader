package com.smarttech.socialvideodownloader.data.repository

import android.content.Context
import com.smarttech.socialvideodownloader.data.local.DownloadTaskDao
import com.smarttech.socialvideodownloader.data.local.DownloadTaskEntity
import com.smarttech.socialvideodownloader.data.preferences.UserPreferencesRepository
import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.domain.model.EnqueueOutcome
import com.smarttech.socialvideodownloader.domain.model.EnqueueResult
import com.smarttech.socialvideodownloader.downloader.engine.DownloadEngine
import com.smarttech.socialvideodownloader.downloader.engine.DownloadExecutionResult
import com.smarttech.socialvideodownloader.downloader.engine.DownloadFormatPlanner
import com.smarttech.socialvideodownloader.downloader.engine.RetryPolicy
import com.smarttech.socialvideodownloader.downloader.service.DownloadNotificationHelper
import com.smarttech.socialvideodownloader.downloader.service.DownloadService
import com.smarttech.socialvideodownloader.downloader.storage.MediaStorageManager
import com.smarttech.socialvideodownloader.utils.DiagnosticCategory
import com.smarttech.socialvideodownloader.utils.DiagnosticLevel
import com.smarttech.socialvideodownloader.utils.DiagnosticLogger
import com.smarttech.socialvideodownloader.utils.NetworkChecker
import com.smarttech.socialvideodownloader.utils.UrlValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Room-backed download queue manager and repository.
 *
 * Responsibilities:
 * - Duplicate prevention across queued/active/paused tasks.
 * - Configurable concurrency limiter (default = 1, user-configurable 1..3).
 * - Reliable pause (preserving .part files), resume/retry, cancel (cleaning temp files), and delete.
 * - Launches DownloadService Foreground Service while tasks are queued or active.
 */
class DownloadManagerRepository(
    context: Context,
    private val taskDao: DownloadTaskDao,
    private val historyRepository: DownloadHistoryRepository,
    private val downloadEngine: DownloadEngine,
    private val storageManager: MediaStorageManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val notificationHelper: DownloadNotificationHelper,
    private val libraryRepository: DownloadRepository? = null,
    private val retryPolicy: RetryPolicy = RetryPolicy(),
    private val networkChecker: NetworkChecker? = null,
    private val diagnosticLogger: DiagnosticLogger? = null
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val schedulerMutex = Mutex()
    private val runningJobs = ConcurrentHashMap<String, Job>()

    val tasksFlow: StateFlow<List<DownloadTask>> = taskDao.observeAllTasks()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    fun observeTask(taskId: String): Flow<DownloadTask?> =
        tasksFlow.map { list -> list.firstOrNull { it.taskId == taskId } }

    fun hasRunningWorkers(): Boolean = runningJobs.values.any { it.isActive }

    suspend fun recoverInterruptedTasksOnStartup() {
        val now = System.currentTimeMillis()
        val interrupted = taskDao.getActiveTasks()
        interrupted.forEach { entity ->
            val partialStatus = storageManager.inspectTaskTempDir(entity.taskId)
            val verifiedBytes = partialStatus.totalBytes
            val pct = if (entity.totalBytes != null && entity.totalBytes > 0L && verifiedBytes > 0L) {
                ((verifiedBytes.toFloat() / entity.totalBytes.toFloat()) * 100f).coerceIn(0f, 99f)
            } else {
                0f
            }
            val hasSourceUrl = entity.sourceUrl.isNotBlank()
            val canResume = hasSourceUrl && (partialStatus.hasPartialFiles || entity.errorCode != DownloadErrorCode.EXPIRED_OR_FORBIDDEN_URL.name)
            val detail = when {
                !hasSourceUrl -> "Source link unavailable; cannot resume automatically."
                partialStatus.hasPartialFiles -> "Interrupted; verified ${verifiedBytes}B partial data on disk."
                else -> "Interrupted before saving partial data; retry required."
            }
            taskDao.updateRecoveredTaskState(
                taskId = entity.taskId,
                downloadedBytes = verifiedBytes,
                progressPercent = pct,
                errorCode = DownloadErrorCode.PROCESS_INTERRUPTED.name,
                errorDetail = detail,
                canResume = canResume,
                nowMs = now
            )
            diagnosticLogger?.logAsync(
                level = DiagnosticLevel.WARN,
                category = DiagnosticCategory.RECOVERY,
                code = DownloadErrorCode.PROCESS_INTERRUPTED.name,
                message = "Recovered task (bytes=$verifiedBytes, resumable=$canResume)",
                rawUrl = entity.sanitizedSourceUrl
            )
        }
    }

    suspend fun enqueueDownload(spec: DownloadRequestSpec): EnqueueResult {
        val cleanUrl = spec.sourceUrl.trim()
        val formatId = spec.primaryFormat.formatId
        val audioFormatId = if (spec.formatMode == DownloadFormatMode.VIDEO_AUDIO_PAIR) {
            spec.pairedAudioFormat?.formatId
        } else null
        val targetExt = spec.targetContainer.lowercase()

        val dedupeKey = DownloadFormatPlanner.buildDedupeKey(
            normalizedUrl = cleanUrl,
            formatMode = spec.formatMode,
            formatId = formatId,
            audioFormatId = audioFormatId,
            targetContainer = targetExt
        )

        if (taskDao.countActiveDuplicate(dedupeKey) > 0) {
            return EnqueueResult(outcome = EnqueueOutcome.DUPLICATE)
        }

        val now = System.currentTimeMillis()
        val taskId = UUID.randomUUID().toString()
        val nextPos = taskDao.getMaxQueuePosition() + 1

        val estimatedTotal = when (spec.formatMode) {
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> {
                val v = spec.primaryFormat.filesizeBytes
                val a = spec.pairedAudioFormat?.filesizeBytes
                if (v != null && a != null) v + a else v ?: a
            }
            else -> spec.primaryFormat.filesizeBytes
        }

        val entity = DownloadTaskEntity(
            taskId = taskId,
            dedupeKey = dedupeKey,
            sourceUrl = cleanUrl,
            sanitizedSourceUrl = UrlValidator.sanitizeForLog(cleanUrl),
            title = spec.videoInfo.title,
            thumbnailUrl = spec.videoInfo.thumbnailUrl,
            extractor = spec.videoInfo.extractor,
            durationSeconds = spec.videoInfo.durationSeconds,
            formatId = formatId,
            audioFormatId = audioFormatId,
            formatMode = spec.formatMode.name,
            targetContainer = targetExt,
            resolutionLabel = DownloadFormatPlanner.buildResolutionLabel(spec),
            destination = spec.destination.name,
            status = DownloadStatus.QUEUED.name,
            queuePosition = nextPos,
            progressPercent = 0f,
            downloadedBytes = 0L,
            totalBytes = estimatedTotal,
            speedBytesPerSec = null,
            etaSeconds = null,
            outputUri = null,
            outputDisplayName = null,
            outputMimeType = null,
            outputSizeBytes = null,
            errorCode = null,
            errorDetail = null,
            canResume = true,
            createdAtMs = now,
            updatedAtMs = now,
            completedAtMs = null
        )

        taskDao.upsert(entity)
        DownloadService.startQueue(appContext)
        triggerQueueProcessing()
        return EnqueueResult(outcome = EnqueueOutcome.ENQUEUED, taskId = taskId)
    }

    fun triggerQueueProcessing() {
        scope.launch {
            dispatchNextAvailableTasks()
        }
    }

    private suspend fun dispatchNextAvailableTasks() = schedulerMutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        val maxConcurrent = prefs.maxConcurrentDownloads.coerceIn(1, 3)

        // Clean up finished job references
        runningJobs.entries.removeIf { !it.value.isActive }
        val availableSlots = maxConcurrent - runningJobs.size
        if (availableSlots <= 0) return@withLock

        val queued = taskDao.getQueuedTasksOrdered().take(availableSlots)
        queued.forEach { entity ->
            if (!runningJobs.containsKey(entity.taskId)) {
                val job = scope.launch {
                    runTask(entity.toDomain())
                }
                runningJobs[entity.taskId] = job
            }
        }
    }

    private suspend fun runTask(task: DownloadTask) {
        try {
            val now = System.currentTimeMillis()
            taskDao.updateProgress(
                taskId = task.taskId,
                status = DownloadStatus.PREPARING.name,
                progressPercent = task.progressPercent,
                downloadedBytes = task.downloadedBytes,
                totalBytes = task.totalBytes,
                speedBytesPerSec = null,
                etaSeconds = null,
                updatedAtMs = now
            )

            // Throttle Room progress writes to reduce disk I/O, battery draw, and Compose churn
            var lastDbWriteMs = 0L
            var lastStage = DownloadStatus.PREPARING
            var lastPercent = task.progressPercent

            var attempt = 0
            var result: DownloadExecutionResult
            while (true) {
                result = downloadEngine.execute(task) { progress ->
                    val emitNow = System.currentTimeMillis()
                    val stageChanged = progress.stage != lastStage
                    val percentDelta = kotlin.math.abs(progress.percent - lastPercent)
                    val intervalElapsed = (emitNow - lastDbWriteMs) >= PROGRESS_DB_THROTTLE_MS
                    if (stageChanged || intervalElapsed || percentDelta >= PROGRESS_MIN_DELTA_PCT || progress.stage.isTerminal) {
                        lastDbWriteMs = emitNow
                        lastStage = progress.stage
                        lastPercent = progress.percent
                        scope.launch {
                            taskDao.updateProgress(
                                taskId = progress.taskId,
                                status = progress.stage.name,
                                progressPercent = progress.percent,
                                downloadedBytes = progress.downloadedBytes,
                                totalBytes = progress.totalBytes,
                                speedBytesPerSec = progress.speedBytesPerSec,
                                etaSeconds = progress.etaSeconds,
                                updatedAtMs = emitNow
                            )
                        }
                    }
                }

                if (result is DownloadExecutionResult.Failed &&
                    retryPolicy.shouldRetry(result.code, attempt) &&
                    (networkChecker?.isNetworkAvailable() != false)
                ) {
                    val delayMs = retryPolicy.computeDelayMs(result.code, attempt)
                    diagnosticLogger?.logAsync(
                        level = DiagnosticLevel.WARN,
                        category = DiagnosticCategory.DOWNLOAD,
                        code = "RETRY_${result.code.name}",
                        message = "Retry attempt ${attempt + 1}/${retryPolicy.maxRetries} in ${delayMs}ms",
                        rawUrl = task.sanitizedSourceUrl
                    )
                    attempt++
                    delay(delayMs)
                    val latest = taskDao.getById(task.taskId)?.toDomain()
                    if (latest == null || latest.status == DownloadStatus.CANCELLED || latest.status == DownloadStatus.PAUSED) {
                        break
                    }
                    continue
                }
                break
            }

            when (result) {
                is DownloadExecutionResult.Completed -> {
                    val saved = result.saved
                    val completedAt = System.currentTimeMillis()
                    taskDao.markCompleted(
                        taskId = task.taskId,
                        outputUri = saved.uriString,
                        displayName = saved.displayName,
                        mimeType = saved.mimeType,
                        sizeBytes = saved.sizeBytes,
                        nowMs = completedAt
                    )
                    runCatching {
                        historyRepository.recordCompletedDownload(
                            sanitizedSourceUrl = task.sanitizedSourceUrl,
                            title = task.title,
                            extractor = task.extractor,
                            thumbnailUrl = task.thumbnailUrl,
                            durationSeconds = task.durationSeconds,
                            formatId = task.formatId,
                            ext = task.targetContainer,
                            outputUri = saved.uriString
                        )
                    }
                    runCatching {
                        libraryRepository?.recordCompletedTask(
                            task = task,
                            outputUri = saved.uriString,
                            displayName = saved.displayName,
                            mimeType = saved.mimeType,
                            sizeBytes = saved.sizeBytes,
                            completedAtMs = completedAt
                        )
                    }
                    diagnosticLogger?.logAsync(
                        level = DiagnosticLevel.INFO,
                        category = DiagnosticCategory.DOWNLOAD,
                        code = "COMPLETED",
                        message = "Saved ${saved.sizeBytes}B (${task.targetContainer})",
                        rawUrl = task.sanitizedSourceUrl
                    )
                    taskDao.getById(task.taskId)?.toDomain()?.let {
                        notificationHelper.showCompletedNotification(it)
                    }
                }

                is DownloadExecutionResult.Paused -> {
                    taskDao.updateTerminalOrPausedState(
                        taskId = task.taskId,
                        status = DownloadStatus.PAUSED.name,
                        errorCode = null,
                        errorDetail = null,
                        canResume = result.canResume,
                        updatedAtMs = System.currentTimeMillis()
                    )
                }

                DownloadExecutionResult.Cancelled -> {
                    val nowMs = System.currentTimeMillis()
                    taskDao.updateTerminalOrPausedState(
                        taskId = task.taskId,
                        status = DownloadStatus.CANCELLED.name,
                        errorCode = DownloadErrorCode.CANCELLED.name,
                        errorDetail = null,
                        canResume = false,
                        updatedAtMs = nowMs
                    )
                    runCatching {
                        libraryRepository?.recordTerminalFailureOrCancel(task, DownloadStatus.CANCELLED, nowMs)
                    }
                }

                is DownloadExecutionResult.Failed -> {
                    val nowMs = System.currentTimeMillis()
                    taskDao.updateTerminalOrPausedState(
                        taskId = task.taskId,
                        status = DownloadStatus.FAILED.name,
                        errorCode = result.code.name,
                        errorDetail = result.detail,
                        canResume = result.canResume,
                        updatedAtMs = nowMs
                    )
                    runCatching {
                        libraryRepository?.recordTerminalFailureOrCancel(task, DownloadStatus.FAILED, nowMs)
                    }
                    diagnosticLogger?.logAsync(
                        level = DiagnosticLevel.ERROR,
                        category = if (result.code == DownloadErrorCode.FFMPEG_FAILED || result.code == DownloadErrorCode.FFMPEG_UNAVAILABLE) {
                            DiagnosticCategory.FFMPEG
                        } else {
                            DiagnosticCategory.DOWNLOAD
                        },
                        code = result.code.name,
                        message = result.detail ?: "Download failed",
                        rawUrl = task.sanitizedSourceUrl
                    )
                    taskDao.getById(task.taskId)?.toDomain()?.let {
                        notificationHelper.showFailedNotification(it)
                    }
                }
            }
        } catch (_: CancellationException) {
            // Leave current persisted state if explicitly paused/cancelled
        } catch (e: Throwable) {
            taskDao.updateTerminalOrPausedState(
                taskId = task.taskId,
                status = DownloadStatus.FAILED.name,
                errorCode = DownloadErrorCode.DOWNLOAD_FAILED.name,
                errorDetail = e::class.java.simpleName,
                canResume = true,
                updatedAtMs = System.currentTimeMillis()
            )
            diagnosticLogger?.logAsync(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.DOWNLOAD,
                code = DownloadErrorCode.DOWNLOAD_FAILED.name,
                message = "Worker exception: ${e::class.java.simpleName}",
                rawUrl = task.sanitizedSourceUrl
            )
        } finally {
            runningJobs.remove(task.taskId)
            dispatchNextAvailableTasks()
        }
    }

    suspend fun pauseTask(taskId: String) {
        val current = taskDao.getById(taskId)?.toDomain() ?: return
        when (current.status) {
            DownloadStatus.QUEUED -> {
                taskDao.updateTerminalOrPausedState(
                    taskId = taskId,
                    status = DownloadStatus.PAUSED.name,
                    errorCode = null,
                    errorDetail = null,
                    canResume = true,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            DownloadStatus.PREPARING, DownloadStatus.DOWNLOADING -> {
                downloadEngine.requestPause(taskId)
            }
            else -> Unit
        }
    }

    suspend fun pauseAllActiveForSystemTimeout() {
        val active = taskDao.getActiveTasks()
        active.forEach { entity ->
            downloadEngine.requestPause(entity.taskId)
            taskDao.updateTerminalOrPausedState(
                taskId = entity.taskId,
                status = DownloadStatus.PAUSED.name,
                errorCode = DownloadErrorCode.PROCESS_INTERRUPTED.name,
                errorDetail = "System FGS timeout",
                canResume = true,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun resumeOrRetryTask(taskId: String) {
        val current = taskDao.getById(taskId)?.toDomain() ?: return
        if (current.sourceUrl.isBlank()) return
        if (current.status != DownloadStatus.PAUSED &&
            current.status != DownloadStatus.FAILED &&
            current.status != DownloadStatus.CANCELLED
        ) return

        val nextPos = taskDao.getMaxQueuePosition() + 1
        taskDao.requeueTask(
            taskId = taskId,
            queuePosition = nextPos,
            updatedAtMs = System.currentTimeMillis()
        )
        DownloadService.startQueue(appContext)
        triggerQueueProcessing()
    }

    suspend fun cancelTask(taskId: String) {
        val current = taskDao.getById(taskId)?.toDomain() ?: return
        if (current.status.isActive) {
            downloadEngine.requestCancel(taskId)
        } else {
            storageManager.deleteTaskTempDir(taskId)
            taskDao.updateTerminalOrPausedState(
                taskId = taskId,
                status = DownloadStatus.CANCELLED.name,
                errorCode = DownloadErrorCode.CANCELLED.name,
                errorDetail = null,
                canResume = false,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun deleteTask(taskId: String, deleteSavedFile: Boolean) {
        val current = taskDao.getById(taskId)?.toDomain()
        if (current != null && current.status.isActive) {
            downloadEngine.requestCancel(taskId)
        }
        storageManager.deleteTaskTempDir(taskId)
        if (deleteSavedFile && current?.outputUri != null) {
            storageManager.deleteSavedMedia(current.outputUri)
        }
        taskDao.deleteById(taskId)
    }

    suspend fun clearFailedAndCancelled() {
        taskDao.clearInactiveFailedAndCancelled()
    }

    companion object {
        const val PROGRESS_DB_THROTTLE_MS = 500L
        const val PROGRESS_MIN_DELTA_PCT = 2.0f
    }
}
