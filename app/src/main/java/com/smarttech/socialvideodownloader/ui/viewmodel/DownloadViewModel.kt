package com.smarttech.socialvideodownloader.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smarttech.socialvideodownloader.data.preferences.UserPreferencesRepository
import com.smarttech.socialvideodownloader.data.repository.DownloadManagerRepository
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.domain.model.EnqueueOutcome
import com.smarttech.socialvideodownloader.domain.model.FFmpegStatus
import com.smarttech.socialvideodownloader.downloader.ffmpeg.FFmpegStreamMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DownloadFilter {
    ALL,
    ACTIVE,
    QUEUED,
    COMPLETED,
    FAILED
}

data class DownloadUiState(
    val allTasks: List<DownloadTask> = emptyList(),
    val filteredTasks: List<DownloadTask> = emptyList(),
    val activeFilter: DownloadFilter = DownloadFilter.ALL,
    val activeAndQueuedBadgeCount: Int = 0,
    val maxConcurrentDownloads: Int = 1,
    val selectedProgressTask: DownloadTask? = null,
    val selectedDetailsTask: DownloadTask? = null,
    val pendingDeleteTask: DownloadTask? = null,
    val ffmpegStatus: FFmpegStatus = FFmpegStatus()
)

sealed class DownloadEvent {
    data object Enqueued : DownloadEvent()
    data object Duplicate : DownloadEvent()
    data object Deleted : DownloadEvent()
}

class DownloadViewModel(
    private val downloadRepository: DownloadManagerRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val ffmpegStreamMuxer: FFmpegStreamMuxer
) : ViewModel() {

    private val activeFilter = MutableStateFlow(DownloadFilter.ALL)
    private val progressTaskId = MutableStateFlow<String?>(null)
    private val detailsTaskId = MutableStateFlow<String?>(null)
    private val deleteTaskId = MutableStateFlow<String?>(null)
    private val ffmpegStatus = MutableStateFlow(FFmpegStatus())

    private val _events = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    val uiState: StateFlow<DownloadUiState> = combine(
        downloadRepository.tasksFlow,
        activeFilter,
        preferencesRepository.preferencesFlow,
        progressTaskId,
        detailsTaskId
    ) { tasks, filter, prefs, progId, detId ->
        val filtered = when (filter) {
            DownloadFilter.ALL -> tasks
            DownloadFilter.ACTIVE -> tasks.filter { it.status.isActive || it.status == DownloadStatus.PAUSED }
            DownloadFilter.QUEUED -> tasks.filter { it.status == DownloadStatus.QUEUED }
            DownloadFilter.COMPLETED -> tasks.filter { it.status == DownloadStatus.COMPLETED }
            DownloadFilter.FAILED -> tasks.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }
        }
        val badgeCount = tasks.count { it.status.isActive || it.status == DownloadStatus.QUEUED }
        DownloadUiState(
            allTasks = tasks,
            filteredTasks = filtered,
            activeFilter = filter,
            activeAndQueuedBadgeCount = badgeCount,
            maxConcurrentDownloads = prefs.maxConcurrentDownloads,
            selectedProgressTask = progId?.let { id -> tasks.firstOrNull { it.taskId == id } },
            selectedDetailsTask = detId?.let { id -> tasks.firstOrNull { it.taskId == id } },
            pendingDeleteTask = deleteTaskId.value?.let { id -> tasks.firstOrNull { it.taskId == id } },
            ffmpegStatus = ffmpegStatus.value
        )
    }.combine(deleteTaskId) { state, delId ->
        state.copy(pendingDeleteTask = delId?.let { id -> state.allTasks.firstOrNull { it.taskId == id } })
    }.combine(ffmpegStatus) { state, ff ->
        state.copy(ffmpegStatus = ff)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DownloadUiState()
    )

    fun refreshFFmpegStatus() {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) {
                ffmpegStreamMuxer.getStatus()
            }
            ffmpegStatus.value = status
        }
    }

    fun setFilter(filter: DownloadFilter) {
        activeFilter.value = filter
    }

    fun setMaxConcurrentDownloads(limit: Int) {
        viewModelScope.launch {
            preferencesRepository.setMaxConcurrentDownloads(limit)
            downloadRepository.triggerQueueProcessing()
        }
    }

    fun enqueueDownload(spec: DownloadRequestSpec) {
        viewModelScope.launch {
            val result = downloadRepository.enqueueDownload(spec)
            when (result.outcome) {
                EnqueueOutcome.ENQUEUED -> _events.tryEmit(DownloadEvent.Enqueued)
                EnqueueOutcome.DUPLICATE -> _events.tryEmit(DownloadEvent.Duplicate)
            }
        }
    }

    fun pauseTask(taskId: String) {
        viewModelScope.launch { downloadRepository.pauseTask(taskId) }
    }

    fun resumeOrRetryTask(taskId: String) {
        viewModelScope.launch { downloadRepository.resumeOrRetryTask(taskId) }
    }

    fun cancelTask(taskId: String) {
        viewModelScope.launch { downloadRepository.cancelTask(taskId) }
    }

    fun openProgressSheet(taskId: String) {
        progressTaskId.value = taskId
    }

    fun dismissProgressSheet() {
        progressTaskId.value = null
    }

    fun openDetailsDialog(taskId: String) {
        detailsTaskId.value = taskId
    }

    fun dismissDetailsDialog() {
        detailsTaskId.value = null
    }

    fun requestDeleteTask(taskId: String) {
        deleteTaskId.value = taskId
    }

    fun dismissDeleteDialog() {
        deleteTaskId.value = null
    }

    fun confirmDeleteTask(taskId: String, deleteSavedFile: Boolean) {
        deleteTaskId.value = null
        if (detailsTaskId.value == taskId) detailsTaskId.value = null
        if (progressTaskId.value == taskId) progressTaskId.value = null
        viewModelScope.launch {
            downloadRepository.deleteTask(taskId, deleteSavedFile)
            _events.tryEmit(DownloadEvent.Deleted)
        }
    }

    fun clearFailedAndCancelled() {
        viewModelScope.launch {
            downloadRepository.clearFailedAndCancelled()
        }
    }

    class Factory(
        private val downloadRepository: DownloadManagerRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val ffmpegStreamMuxer: FFmpegStreamMuxer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DownloadViewModel(
                downloadRepository = downloadRepository,
                preferencesRepository = preferencesRepository,
                ffmpegStreamMuxer = ffmpegStreamMuxer
            ) as T
        }
    }
}
