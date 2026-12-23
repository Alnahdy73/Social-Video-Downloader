package com.smarttech.socialvideodownloader.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smarttech.socialvideodownloader.data.preferences.UserPreferencesRepository
import com.smarttech.socialvideodownloader.data.repository.DownloadRepository
import com.smarttech.socialvideodownloader.domain.model.BatchDeleteSummary
import com.smarttech.socialvideodownloader.domain.model.DownloadsSubTab
import com.smarttech.socialvideodownloader.domain.model.LibraryFilter
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.LibrarySort
import com.smarttech.socialvideodownloader.domain.model.LibraryTab
import com.smarttech.socialvideodownloader.domain.model.LibraryViewMode
import com.smarttech.socialvideodownloader.domain.model.MediaRenameResult
import com.smarttech.socialvideodownloader.domain.model.MediaSyncSummary
import com.smarttech.socialvideodownloader.domain.model.StorageStats
import com.smarttech.socialvideodownloader.utils.MediaSearchMatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeleteConfirmationRequest(
    val items: List<LibraryMediaItem>
) {
    val isBatch: Boolean get() = items.size > 1
    val ids: Set<Long> get() = items.map { it.id }.toSet()
    val hasPhysicalFiles: Boolean
        get() = items.any { it.isCompleted && !it.filePathOrUri.isNullOrBlank() && !it.isMissing }
}

data class LibraryUiState(
    val allItems: List<LibraryMediaItem> = emptyList(),
    val historyItems: List<LibraryMediaItem> = emptyList(),
    val libraryItems: List<LibraryMediaItem> = emptyList(),
    val favoriteItems: List<LibraryMediaItem> = emptyList(),
    val storageStats: StorageStats = StorageStats(),
    val downloadsSubTab: DownloadsSubTab = DownloadsSubTab.QUEUE,
    val historyFilter: LibraryFilter = LibraryFilter.ALL,
    val historySort: LibrarySort = LibrarySort.NEWEST,
    val historySearchQuery: String = "",
    val libraryTab: LibraryTab = LibraryTab.VIDEOS,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.GRID,
    val librarySearchQuery: String = "",
    val favoritesSearchQuery: String = "",
    val selectedStorageIds: Set<Long> = emptySet(),
    val isStorageSelectionMode: Boolean = false,
    val isSyncing: Boolean = false,
    val selectedDetailsItem: LibraryMediaItem? = null,
    val pendingRenameItem: LibraryMediaItem? = null,
    val pendingDeleteRequest: DeleteConfirmationRequest? = null,
    val showClearHistoryConfirm: Boolean = false,
    val activePlayerItem: LibraryMediaItem? = null
)

sealed interface LibraryEvent {
    data class Renamed(val newFileName: String) : LibraryEvent
    data class RenameFailed(val reason: String) : LibraryEvent
    data class Deleted(val summary: BatchDeleteSummary, val deletedPhysical: Boolean) : LibraryEvent
    data class HistoryCleared(val count: Int) : LibraryEvent
    data class SyncCompleted(val summary: MediaSyncSummary) : LibraryEvent
    data class FavoriteUpdated(val isFavorite: Boolean) : LibraryEvent
    data object PlaybackUnavailable : LibraryEvent
}

private data class LibraryControlsState(
    val downloadsSubTab: DownloadsSubTab = DownloadsSubTab.QUEUE,
    val historyFilter: LibraryFilter = LibraryFilter.ALL,
    val historySort: LibrarySort = LibrarySort.NEWEST,
    val historySearchQuery: String = "",
    val libraryTab: LibraryTab = LibraryTab.VIDEOS,
    val librarySearchQuery: String = "",
    val favoritesSearchQuery: String = "",
    val selectedStorageIds: Set<Long> = emptySet(),
    val isSyncing: Boolean = false,
    val selectedDetailsId: Long? = null,
    val pendingRenameId: Long? = null,
    val pendingDeleteIds: Set<Long>? = null,
    val showClearHistoryConfirm: Boolean = false,
    val activePlayerId: Long? = null
)

class LibraryViewModel(
    private val downloadRepository: DownloadRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val controls = MutableStateFlow(LibraryControlsState())

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<LibraryEvent> = _events.asSharedFlow()

    val uiState: StateFlow<LibraryUiState> = combine(
        downloadRepository.allItemsFlow,
        preferencesRepository.preferencesFlow,
        controls
    ) { allItems, prefs, c ->
        val viewMode = if (prefs.libraryGridMode) LibraryViewMode.GRID else LibraryViewMode.LIST

        val historyItems = MediaSearchMatcher.filterAndSort(
            items = allItems,
            filter = c.historyFilter,
            sort = c.historySort,
            query = c.historySearchQuery
        )

        val completedOnly = allItems.filter { it.isCompleted }
        val libraryBaseFilter = when (c.libraryTab) {
            LibraryTab.VIDEOS -> LibraryFilter.VIDEOS
            LibraryTab.AUDIO -> LibraryFilter.AUDIO
            LibraryTab.FAVORITES -> LibraryFilter.FAVORITES
        }
        val libraryItems = MediaSearchMatcher.filterAndSort(
            items = completedOnly,
            filter = libraryBaseFilter,
            sort = LibrarySort.NEWEST,
            query = c.librarySearchQuery
        )

        val favoriteItems = MediaSearchMatcher.filterAndSort(
            items = allItems,
            filter = LibraryFilter.FAVORITES,
            sort = LibrarySort.NEWEST,
            query = c.favoritesSearchQuery
        )

        val stats = MediaSearchMatcher.computeStorageStats(allItems)
        val byId = allItems.associateBy { it.id }

        val validSelection = c.selectedStorageIds.filter { it in byId }.toSet()
        val pendingDeleteItems = c.pendingDeleteIds
            ?.mapNotNull { byId[it] }
            ?.takeIf { it.isNotEmpty() }

        LibraryUiState(
            allItems = allItems,
            historyItems = historyItems,
            libraryItems = libraryItems,
            favoriteItems = favoriteItems,
            storageStats = stats,
            downloadsSubTab = c.downloadsSubTab,
            historyFilter = c.historyFilter,
            historySort = c.historySort,
            historySearchQuery = c.historySearchQuery,
            libraryTab = c.libraryTab,
            libraryViewMode = viewMode,
            librarySearchQuery = c.librarySearchQuery,
            favoritesSearchQuery = c.favoritesSearchQuery,
            selectedStorageIds = validSelection,
            isStorageSelectionMode = validSelection.isNotEmpty(),
            isSyncing = c.isSyncing,
            selectedDetailsItem = c.selectedDetailsId?.let { byId[it] },
            pendingRenameItem = c.pendingRenameId?.let { byId[it] },
            pendingDeleteRequest = pendingDeleteItems?.let { DeleteConfirmationRequest(it) },
            showClearHistoryConfirm = c.showClearHistoryConfirm,
            activePlayerItem = c.activePlayerId?.let { byId[it] }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState()
    )

    fun setDownloadsSubTab(tab: DownloadsSubTab) {
        controls.update { it.copy(downloadsSubTab = tab) }
    }

    fun setHistoryFilter(filter: LibraryFilter) {
        controls.update { it.copy(historyFilter = filter) }
    }

    fun setHistorySort(sort: LibrarySort) {
        controls.update { it.copy(historySort = sort) }
    }

    fun setHistorySearchQuery(query: String) {
        controls.update { it.copy(historySearchQuery = query) }
    }

    fun setLibraryTab(tab: LibraryTab) {
        controls.update { it.copy(libraryTab = tab) }
    }

    fun setLibrarySearchQuery(query: String) {
        controls.update { it.copy(librarySearchQuery = query) }
    }

    fun setFavoritesSearchQuery(query: String) {
        controls.update { it.copy(favoritesSearchQuery = query) }
    }

    fun toggleLibraryViewMode() {
        val nextGrid = uiState.value.libraryViewMode != LibraryViewMode.GRID
        viewModelScope.launch {
            preferencesRepository.setLibraryGridMode(nextGrid)
        }
    }

    fun toggleFavorite(id: Long) {
        viewModelScope.launch {
            val isNowFavorite = downloadRepository.toggleFavorite(id)
            _events.emit(LibraryEvent.FavoriteUpdated(isNowFavorite))
        }
    }

    fun openDetails(item: LibraryMediaItem) {
        controls.update { it.copy(selectedDetailsId = item.id) }
    }

    fun dismissDetails() {
        controls.update { it.copy(selectedDetailsId = null) }
    }

    fun requestRename(item: LibraryMediaItem) {
        controls.update { it.copy(selectedDetailsId = null, pendingRenameId = item.id) }
    }

    fun dismissRename() {
        controls.update { it.copy(pendingRenameId = null) }
    }

    fun confirmRename(id: Long, newTitle: String) {
        controls.update { it.copy(pendingRenameId = null) }
        viewModelScope.launch {
            when (val result = downloadRepository.renameMediaItem(id, newTitle)) {
                is MediaRenameResult.Success -> _events.emit(LibraryEvent.Renamed(result.newFileName))
                is MediaRenameResult.Failure -> _events.emit(LibraryEvent.RenameFailed(result.reason))
            }
        }
    }

    fun requestDeleteSingle(item: LibraryMediaItem) {
        controls.update { it.copy(selectedDetailsId = null, pendingDeleteIds = setOf(item.id)) }
    }

    fun requestDeleteSelected() {
        val ids = controls.value.selectedStorageIds
        if (ids.isEmpty()) return
        controls.update { it.copy(pendingDeleteIds = ids) }
    }

    fun dismissDelete() {
        controls.update { it.copy(pendingDeleteIds = null) }
    }

    fun confirmDelete(deletePhysicalFiles: Boolean) {
        val ids = controls.value.pendingDeleteIds ?: return
        controls.update {
            it.copy(
                pendingDeleteIds = null,
                selectedStorageIds = it.selectedStorageIds - ids,
                selectedDetailsId = it.selectedDetailsId?.takeIf { id -> id !in ids },
                activePlayerId = it.activePlayerId?.takeIf { id -> id !in ids }
            )
        }
        viewModelScope.launch {
            val summary = downloadRepository.deleteMultiple(ids, deletePhysicalFiles)
            _events.emit(LibraryEvent.Deleted(summary, deletedPhysical = deletePhysicalFiles))
        }
    }

    fun removeHistoryRecordOnly(id: Long) {
        controls.update {
            it.copy(
                selectedDetailsId = it.selectedDetailsId?.takeIf { d -> d != id },
                activePlayerId = it.activePlayerId?.takeIf { p -> p != id }
            )
        }
        viewModelScope.launch {
            val removed = downloadRepository.removeHistoryRecordOnly(id)
            if (removed) {
                _events.emit(
                    LibraryEvent.Deleted(
                        summary = BatchDeleteSummary(deletedRecordsCount = 1, deletedFilesCount = 0),
                        deletedPhysical = false
                    )
                )
            }
        }
    }

    fun requestClearCompletedHistory() {
        controls.update { it.copy(showClearHistoryConfirm = true) }
    }

    fun dismissClearCompletedHistory() {
        controls.update { it.copy(showClearHistoryConfirm = false) }
    }

    fun confirmClearCompletedHistoryRecordsOnly() {
        controls.update { it.copy(showClearHistoryConfirm = false, selectedStorageIds = emptySet()) }
        viewModelScope.launch {
            val count = downloadRepository.clearCompletedHistoryRecordsOnly()
            _events.emit(LibraryEvent.HistoryCleared(count))
        }
    }

    fun toggleStorageSelection(id: Long) {
        controls.update { state ->
            val next = if (id in state.selectedStorageIds) {
                state.selectedStorageIds - id
            } else {
                state.selectedStorageIds + id
            }
            state.copy(selectedStorageIds = next)
        }
    }

    fun selectAllLargestInStorage() {
        val ids = uiState.value.storageStats.largestFiles.map { it.id }.toSet()
        controls.update { it.copy(selectedStorageIds = ids) }
    }

    fun clearStorageSelection() {
        controls.update { it.copy(selectedStorageIds = emptySet()) }
    }

    fun syncMissingFiles() {
        if (controls.value.isSyncing) return
        controls.update { it.copy(isSyncing = true) }
        viewModelScope.launch {
            try {
                val summary = downloadRepository.syncAndDetectMissingFiles()
                _events.emit(LibraryEvent.SyncCompleted(summary))
            } finally {
                controls.update { it.copy(isSyncing = false) }
            }
        }
    }

    fun openPlayer(item: LibraryMediaItem) {
        if (!item.canPlayLocally) {
            viewModelScope.launch { _events.emit(LibraryEvent.PlaybackUnavailable) }
            return
        }
        controls.update { it.copy(selectedDetailsId = null, activePlayerId = item.id) }
    }

    fun closePlayer() {
        controls.update { it.copy(activePlayerId = null) }
    }

    class Factory(
        private val downloadRepository: DownloadRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(downloadRepository, preferencesRepository) as T
        }
    }
}
