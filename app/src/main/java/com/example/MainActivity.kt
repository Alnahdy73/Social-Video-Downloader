package com.example

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttech.socialvideodownloader.SocialVideoDownloaderApp
import com.smarttech.socialvideodownloader.data.preferences.AppLanguage
import com.smarttech.socialvideodownloader.data.preferences.AppThemeMode
import com.smarttech.socialvideodownloader.data.preferences.UserPreferences
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.downloader.service.DownloadNotificationHelper
import com.smarttech.socialvideodownloader.ui.components.ClearCompletedHistoryDialog
import com.smarttech.socialvideodownloader.ui.components.DeleteMediaConfirmDialog
import com.smarttech.socialvideodownloader.ui.components.DiagnosticReportSheet
import com.smarttech.socialvideodownloader.ui.components.EngineDiagnosticsSheet
import com.smarttech.socialvideodownloader.ui.components.MediaFileDetailsSheet
import com.smarttech.socialvideodownloader.ui.components.RenameMediaDialog
import com.smarttech.socialvideodownloader.ui.screens.DownloadHistoryContent
import com.smarttech.socialvideodownloader.ui.screens.DownloadsScreen
import com.smarttech.socialvideodownloader.ui.screens.ExtractionScreen
import com.smarttech.socialvideodownloader.ui.screens.FavoritesScreen
import com.smarttech.socialvideodownloader.ui.screens.LibraryScreen
import com.smarttech.socialvideodownloader.ui.screens.MediaPlayerScreen
import com.smarttech.socialvideodownloader.ui.screens.SettingsScreen
import com.smarttech.socialvideodownloader.ui.screens.StorageManagementScreen
import com.smarttech.socialvideodownloader.ui.theme.SocialVideoDownloaderTheme
import com.smarttech.socialvideodownloader.ui.viewmodel.DownloadEvent
import com.smarttech.socialvideodownloader.ui.viewmodel.DownloadViewModel
import com.smarttech.socialvideodownloader.ui.viewmodel.ExtractionViewModel
import com.smarttech.socialvideodownloader.ui.viewmodel.LibraryEvent
import com.smarttech.socialvideodownloader.ui.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch
import java.util.Locale

private enum class RootTab(val testTag: String) {
    HOME("nav_home"),
    DOWNLOADS("nav_downloads"),
    LIBRARY("nav_library"),
    FAVORITES("nav_favorites")
}

class MainActivity : ComponentActivity() {

    private val appContainer by lazy {
        (application as SocialVideoDownloaderApp).container
    }

    private val extractionViewModel: ExtractionViewModel by viewModels {
        ExtractionViewModel.Factory(appContainer.videoExtractionRepository)
    }

    private val downloadViewModel: DownloadViewModel by viewModels {
        DownloadViewModel.Factory(
            downloadRepository = appContainer.downloadManagerRepository,
            preferencesRepository = appContainer.userPreferencesRepository,
            ffmpegStreamMuxer = appContainer.ffmpegStreamMuxer
        )
    }

    private val libraryViewModel: LibraryViewModel by viewModels {
        LibraryViewModel.Factory(
            downloadRepository = appContainer.downloadRepository,
            preferencesRepository = appContainer.userPreferencesRepository
        )
    }

    private var openDownloadsTabRequest by mutableStateOf(false)
    private var pendingSharedText by mutableStateOf<String?>(null)
    private var pendingPrefillUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openDownloadsTabRequest =
            intent?.getBooleanExtra(DownloadNotificationHelper.EXTRA_OPEN_DOWNLOADS_TAB, false) == true
        if (savedInstanceState == null) {
            pendingPrefillUrl = intent?.getStringExtra(EXTRA_PREFILL_URL)?.takeIf { it.isNotBlank() }
            pendingSharedText = extractSharedText(intent)
        }

        setContent {
            val prefs by appContainer.userPreferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = UserPreferences())
            val extractionUiState by extractionViewModel.uiState.collectAsStateWithLifecycle()
            val downloadUiState by downloadViewModel.uiState.collectAsStateWithLifecycle()
            val libraryUiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
            val diagnosticEvents by remember {
                appContainer.diagnosticLogger.observeRecent()
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            val scope = rememberCoroutineScope()
            val snackbarHostState = remember { SnackbarHostState() }

            var activeTab by remember {
                mutableStateOf(if (openDownloadsTabRequest) RootTab.DOWNLOADS else RootTab.HOME)
            }
            var showStorageScreen by remember { mutableStateOf(false) }
            var showSettingsScreen by remember { mutableStateOf(false) }
            var showDiagnosticsSheet by remember { mutableStateOf(false) }
            var showDiagReportSheet by remember { mutableStateOf(false) }

            LaunchedEffect(openDownloadsTabRequest) {
                if (openDownloadsTabRequest) {
                    activeTab = RootTab.DOWNLOADS
                    showStorageScreen = false
                    showSettingsScreen = false
                    openDownloadsTabRequest = false
                }
            }

            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (prefs.themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            val baseContext = LocalContext.current
            val locales = baseContext.resources.configuration.locales
            val systemLocale = if (!locales.isEmpty) locales[0] else Locale.getDefault()
            val targetLocale = when (prefs.language) {
                AppLanguage.SYSTEM -> systemLocale
                AppLanguage.ENGLISH -> Locale.forLanguageTag("en")
                AppLanguage.ARABIC -> Locale.forLanguageTag("ar")
            }
            val isArabic = targetLocale.language.equals("ar", ignoreCase = true)
            val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

            val localizedContext: Context = remember(baseContext, targetLocale) {
                val config = Configuration(baseContext.resources.configuration)
                config.setLocale(targetLocale)
                config.setLayoutDirection(targetLocale)
                baseContext.createConfigurationContext(config)
            }
            val localizedConfig: Configuration = remember(localizedContext) {
                localizedContext.resources.configuration
            }

            // Preserve Activity-backed Compose owners because createConfigurationContext()
            // returns a detached ContextImpl that breaks rememberLauncherForActivityResult / BackHandler.
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                LocalLayoutDirection provides layoutDirection,
                LocalActivity provides this@MainActivity,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                val enqueuedMsg = stringResource(R.string.msg_download_enqueued)
                val duplicateMsg = stringResource(R.string.msg_download_duplicate)
                val deletedMsg = stringResource(R.string.msg_deleted_successfully)
                val openFailedMsg = stringResource(R.string.msg_open_failed)
                val addedFavMsg = stringResource(R.string.msg_added_favorite)
                val removedFavMsg = stringResource(R.string.msg_removed_favorite)
                val playbackUnavailableMsg = stringResource(R.string.msg_playback_unavailable)
                val logsClearedMsg = stringResource(R.string.msg_logs_cleared)
                val shareReportChooserTitle = stringResource(R.string.action_share_report)
                val sharedInvalidUrlMsg = stringResource(R.string.msg_shared_invalid_url)

                LaunchedEffect(pendingPrefillUrl) {
                    val prefillUrl = pendingPrefillUrl ?: return@LaunchedEffect
                    pendingPrefillUrl = null
                    if (extractionViewModel.onPrefillUrl(prefillUrl)) {
                        libraryViewModel.closePlayer()
                        activeTab = RootTab.HOME
                        showStorageScreen = false
                        showSettingsScreen = false
                        showDiagnosticsSheet = false
                        showDiagReportSheet = false
                    }
                }

                LaunchedEffect(pendingSharedText) {
                    val sharedText = pendingSharedText ?: return@LaunchedEffect
                    pendingSharedText = null
                    val started = extractionViewModel.onSharedUrlReceived(sharedText)
                    if (started) {
                        libraryViewModel.closePlayer()
                        activeTab = RootTab.HOME
                        showStorageScreen = false
                        showSettingsScreen = false
                        showDiagnosticsSheet = false
                        showDiagReportSheet = false
                    } else {
                        snackbarHostState.showSnackbar(sharedInvalidUrlMsg)
                    }
                }

                LaunchedEffect(Unit) {
                    downloadViewModel.events.collect { event ->
                        when (event) {
                            DownloadEvent.Enqueued -> {
                                activeTab = RootTab.DOWNLOADS
                                showStorageScreen = false
                                showSettingsScreen = false
                                snackbarHostState.showSnackbar(enqueuedMsg)
                            }
                            DownloadEvent.Duplicate -> snackbarHostState.showSnackbar(duplicateMsg)
                            DownloadEvent.Deleted -> snackbarHostState.showSnackbar(deletedMsg)
                        }
                    }
                }

                LaunchedEffect(localizedContext) {
                    libraryViewModel.events.collect { event ->
                        val message = when (event) {
                            is LibraryEvent.Renamed ->
                                localizedContext.getString(R.string.msg_renamed_success, event.newFileName)
                            is LibraryEvent.RenameFailed ->
                                localizedContext.getString(R.string.msg_rename_failed, event.reason)
                            is LibraryEvent.Deleted -> {
                                if (event.deletedPhysical) {
                                    localizedContext.getString(
                                        R.string.msg_files_deleted,
                                        event.summary.deletedRecordsCount,
                                        event.summary.deletedFilesCount
                                    )
                                } else {
                                    localizedContext.getString(
                                        R.string.msg_records_removed,
                                        event.summary.deletedRecordsCount
                                    )
                                }
                            }
                            is LibraryEvent.HistoryCleared ->
                                localizedContext.getString(R.string.msg_history_cleared, event.count)
                            is LibraryEvent.SyncCompleted -> {
                                if (event.summary.missingCount == 0 && event.summary.restoredCount == 0) {
                                    localizedContext.getString(
                                        R.string.msg_sync_clean,
                                        event.summary.checkedCount
                                    )
                                } else {
                                    localizedContext.getString(
                                        R.string.msg_sync_missing,
                                        event.summary.missingCount,
                                        event.summary.restoredCount
                                    )
                                }
                            }
                            is LibraryEvent.FavoriteUpdated ->
                                if (event.isFavorite) addedFavMsg else removedFavMsg
                            LibraryEvent.PlaybackUnavailable -> playbackUnavailableMsg
                        }
                        snackbarHostState.showSnackbar(message)
                    }
                }

                val handleOpenTaskFile: (DownloadTask) -> Unit = { task ->
                    val uri = task.outputUri
                    if (!uri.isNullOrBlank()) {
                        val openIntent = appContainer.storageManager.createOpenIntent(uri, task.outputMimeType)
                        if (openIntent != null) {
                            runCatching { startActivity(openIntent) }.onFailure {
                                scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                        }
                    }
                }

                val handleShareTaskFile: (DownloadTask) -> Unit = { task ->
                    val uri = task.outputUri
                    if (!uri.isNullOrBlank()) {
                        val shareIntent = appContainer.storageManager.createShareIntent(
                            uriString = uri,
                            mimeType = task.outputMimeType,
                            title = task.outputDisplayName ?: task.title
                        )
                        if (shareIntent != null) {
                            runCatching { startActivity(shareIntent) }.onFailure {
                                scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                        }
                    }
                }

                val handleOpenLibraryExternal: (LibraryMediaItem) -> Unit = { item ->
                    val uri = item.filePathOrUri
                    if (!uri.isNullOrBlank()) {
                        val openIntent = appContainer.storageManager.createOpenIntent(uri, item.mimeType)
                        if (openIntent != null) {
                            runCatching { startActivity(openIntent) }.onFailure {
                                scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                        }
                    }
                }

                val handleShareLibraryItem: (LibraryMediaItem) -> Unit = { item ->
                    val uri = item.filePathOrUri
                    if (!uri.isNullOrBlank()) {
                        val shareIntent = appContainer.storageManager.createShareIntent(
                            uriString = uri,
                            mimeType = item.mimeType,
                            title = item.fileName ?: item.title
                        )
                        if (shareIntent != null) {
                            runCatching { startActivity(shareIntent) }.onFailure {
                                scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar(openFailedMsg) }
                        }
                    }
                }

                SocialVideoDownloaderTheme(
                    darkTheme = darkTheme,
                    isArabic = isArabic
                ) {
                    val activePlayerItem = libraryUiState.activePlayerItem
                    if (activePlayerItem != null) {
                        MediaPlayerScreen(
                            item = activePlayerItem,
                            onClose = libraryViewModel::closePlayer,
                            onOpenExternally = handleOpenLibraryExternal
                        )
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val useNavRail = maxWidth >= 720.dp

                            val contentSlot: @Composable () -> Unit = {
                                if (showStorageScreen) {
                                    StorageManagementScreen(
                                        uiState = libraryUiState,
                                        onBack = { showStorageScreen = false },
                                        onSyncLibrary = libraryViewModel::syncMissingFiles,
                                        onToggleSelectItem = libraryViewModel::toggleStorageSelection,
                                        onSelectAll = libraryViewModel::selectAllLargestInStorage,
                                        onClearSelection = libraryViewModel::clearStorageSelection,
                                        onDeleteSelected = libraryViewModel::requestDeleteSelected,
                                        onClearCompletedHistoryOnly = libraryViewModel::requestClearCompletedHistory,
                                        onOpenDetails = libraryViewModel::openDetails
                                    )
                                } else if (showSettingsScreen) {
                                    SettingsScreen(
                                        currentLanguage = prefs.language,
                                        currentThemeMode = prefs.themeMode,
                                        maxConcurrentDownloads = prefs.maxConcurrentDownloads,
                                        storageStats = libraryUiState.storageStats,
                                        onBack = { showSettingsScreen = false },
                                        onSelectLanguage = { language ->
                                            scope.launch {
                                                appContainer.userPreferencesRepository.setLanguage(language)
                                            }
                                        },
                                        onSelectThemeMode = { mode ->
                                            scope.launch {
                                                appContainer.userPreferencesRepository.setThemeMode(mode)
                                            }
                                        },
                                        onSetMaxConcurrent = downloadViewModel::setMaxConcurrentDownloads,
                                        onOpenStorageManagement = { showStorageScreen = true },
                                        onOpenEngineDiagnostics = {
                                            downloadViewModel.refreshFFmpegStatus()
                                            showDiagnosticsSheet = true
                                        },
                                        onOpenDiagnosticReport = {
                                            showDiagReportSheet = true
                                        }
                                    )
                                } else {
                                    when (activeTab) {
                                        RootTab.HOME -> {
                                            val completedItems = remember(libraryUiState.allItems) {
                                                libraryUiState.allItems
                                                    .filter { it.isCompleted }
                                                    .sortedByDescending { it.downloadDate }
                                            }
                                            ExtractionScreen(
                                                viewModel = extractionViewModel,
                                                ffmpegStatus = downloadUiState.ffmpegStatus,
                                                onRefreshFFmpegStatus = downloadViewModel::refreshFFmpegStatus,
                                                onEnqueueDownload = downloadViewModel::enqueueDownload,
                                                onOpenSettings = { showSettingsScreen = true },
                                                recentDownloads = completedItems.take(5),
                                                totalCompletedCount = completedItems.size,
                                                onViewAllDownloads = {
                                                    libraryViewModel.setDownloadsSubTab(
                                                        com.smarttech.socialvideodownloader.domain.model.DownloadsSubTab.HISTORY
                                                    )
                                                    activeTab = RootTab.DOWNLOADS
                                                },
                                                onPlayRecent = libraryViewModel::openPlayer,
                                                onShareRecent = handleShareLibraryItem,
                                                onDeleteRecent = libraryViewModel::requestDeleteSingle,
                                                snackbarHostState = snackbarHostState
                                            )
                                        }
                                        RootTab.DOWNLOADS -> DownloadsScreen(
                                            uiState = downloadUiState,
                                            onSelectFilter = downloadViewModel::setFilter,
                                            onSetConcurrency = downloadViewModel::setMaxConcurrentDownloads,
                                            onPause = downloadViewModel::pauseTask,
                                            onResumeOrRetry = downloadViewModel::resumeOrRetryTask,
                                            onCancel = downloadViewModel::cancelTask,
                                            onOpenProgress = downloadViewModel::openProgressSheet,
                                            onDismissProgress = downloadViewModel::dismissProgressSheet,
                                            onOpenDetails = downloadViewModel::openDetailsDialog,
                                            onDismissDetails = downloadViewModel::dismissDetailsDialog,
                                            onRequestDelete = downloadViewModel::requestDeleteTask,
                                            onDismissDelete = downloadViewModel::dismissDeleteDialog,
                                            onConfirmDelete = downloadViewModel::confirmDeleteTask,
                                            onClearFailed = downloadViewModel::clearFailedAndCancelled,
                                            onOpenFile = handleOpenTaskFile,
                                            onShareFile = handleShareTaskFile,
                                            onOpenSettings = { showSettingsScreen = true },
                                            activeSubTab = libraryUiState.downloadsSubTab,
                                            onSelectSubTab = libraryViewModel::setDownloadsSubTab,
                                            historyContent = {
                                                DownloadHistoryContent(
                                                    uiState = libraryUiState,
                                                    onSearchQueryChange = libraryViewModel::setHistorySearchQuery,
                                                    onSelectFilter = libraryViewModel::setHistoryFilter,
                                                    onSelectSort = libraryViewModel::setHistorySort,
                                                    onClearCompletedHistory = libraryViewModel::requestClearCompletedHistory,
                                                    onOpenDetails = libraryViewModel::openDetails,
                                                    onPlay = libraryViewModel::openPlayer,
                                                    onToggleFavorite = libraryViewModel::toggleFavorite,
                                                    onRename = libraryViewModel::requestRename,
                                                    onShare = handleShareLibraryItem,
                                                    onRequestDelete = libraryViewModel::requestDeleteSingle
                                                )
                                            }
                                        )
                                        RootTab.LIBRARY -> LibraryScreen(
                                            uiState = libraryUiState,
                                            onSelectTab = libraryViewModel::setLibraryTab,
                                            onToggleViewMode = libraryViewModel::toggleLibraryViewMode,
                                            onSearchQueryChange = libraryViewModel::setLibrarySearchQuery,
                                            onSyncLibrary = libraryViewModel::syncMissingFiles,
                                            onOpenStorageManager = { showStorageScreen = true },
                                            onOpenSettings = { showSettingsScreen = true },
                                            onPlay = libraryViewModel::openPlayer,
                                            onOpenDetails = libraryViewModel::openDetails,
                                            onToggleFavorite = libraryViewModel::toggleFavorite,
                                            onRename = libraryViewModel::requestRename,
                                            onShare = handleShareLibraryItem,
                                            onRequestDelete = libraryViewModel::requestDeleteSingle
                                        )
                                        RootTab.FAVORITES -> FavoritesScreen(
                                            uiState = libraryUiState,
                                            onSearchQueryChange = libraryViewModel::setFavoritesSearchQuery,
                                            onToggleViewMode = libraryViewModel::toggleLibraryViewMode,
                                            onOpenSettings = { showSettingsScreen = true },
                                            onPlay = libraryViewModel::openPlayer,
                                            onOpenDetails = libraryViewModel::openDetails,
                                            onToggleFavorite = libraryViewModel::toggleFavorite,
                                            onRename = libraryViewModel::requestRename,
                                            onShare = handleShareLibraryItem,
                                            onRequestDelete = libraryViewModel::requestDeleteSingle
                                        )
                                    }
                                }
                            }

                            val hideChromeNav = showStorageScreen || showSettingsScreen
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (hideChromeNav) {
                                    contentSlot()
                                } else if (useNavRail) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        NavigationRail(
                                            modifier = Modifier.fillMaxHeight(),
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                        ) {
                                            RootTab.entries.forEach { tab ->
                                                NavigationRailItem(
                                                    selected = activeTab == tab,
                                                    onClick = { activeTab = tab },
                                                    icon = {
                                                        NavTabIcon(
                                                            tab = tab,
                                                            selected = activeTab == tab,
                                                            downloadsBadge = downloadUiState.activeAndQueuedBadgeCount
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            text = navTabLabel(tab),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    colors = NavigationRailItemDefaults.colors(
                                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                    ),
                                                    modifier = Modifier.testTag(tab.testTag)
                                                )
                                            }
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            contentSlot()
                                        }
                                    }
                                } else {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            contentSlot()
                                        }
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        )
                                        NavigationBar(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            tonalElevation = 0.dp,
                                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                        ) {
                                            RootTab.entries.forEach { tab ->
                                                NavigationBarItem(
                                                    selected = activeTab == tab,
                                                    onClick = { activeTab = tab },
                                                    icon = {
                                                        NavTabIcon(
                                                            tab = tab,
                                                            selected = activeTab == tab,
                                                            downloadsBadge = downloadUiState.activeAndQueuedBadgeCount
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            text = navTabLabel(tab),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                    ),
                                                    modifier = Modifier.testTag(tab.testTag)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Host snackbar globally for Library/History/Storage/Settings events
                                if (activeTab != RootTab.HOME || hideChromeNav) {
                                    SnackbarHost(
                                        hostState = snackbarHostState,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = if (useNavRail) 16.dp else 88.dp)
                                    )
                                }
                            }
                        }

                        // Global Phase 3 sheets & confirmation dialogs
                        libraryUiState.selectedDetailsItem?.let { item ->
                            MediaFileDetailsSheet(
                                item = item,
                                onPlay = { libraryViewModel.openPlayer(item) },
                                onShare = { handleShareLibraryItem(item) },
                                onRename = { libraryViewModel.requestRename(item) },
                                onToggleFavorite = { libraryViewModel.toggleFavorite(item.id) },
                                onDeleteFile = { libraryViewModel.requestDeleteSingle(item) },
                                onRemoveHistoryOnly = { libraryViewModel.removeHistoryRecordOnly(item.id) },
                                onDismiss = libraryViewModel::dismissDetails
                            )
                        }

                        libraryUiState.pendingRenameItem?.let { item ->
                            RenameMediaDialog(
                                item = item,
                                onConfirm = { newTitle -> libraryViewModel.confirmRename(item.id, newTitle) },
                                onDismiss = libraryViewModel::dismissRename
                            )
                        }

                        libraryUiState.pendingDeleteRequest?.let { request ->
                            DeleteMediaConfirmDialog(
                                request = request,
                                onRemoveRecordOnly = { libraryViewModel.confirmDelete(deletePhysicalFiles = false) },
                                onDeletePermanently = { libraryViewModel.confirmDelete(deletePhysicalFiles = true) },
                                onDismiss = libraryViewModel::dismissDelete
                            )
                        }

                        if (libraryUiState.showClearHistoryConfirm) {
                            ClearCompletedHistoryDialog(
                                onConfirm = libraryViewModel::confirmClearCompletedHistoryRecordsOnly,
                                onDismiss = libraryViewModel::dismissClearCompletedHistory
                            )
                        }

                        if (showDiagnosticsSheet) {
                            EngineDiagnosticsSheet(
                                status = extractionUiState.engineStatus,
                                ffmpegStatus = downloadUiState.ffmpegStatus,
                                onDismiss = { showDiagnosticsSheet = false }
                            )
                        }

                        if (showDiagReportSheet) {
                            DiagnosticReportSheet(
                                events = diagnosticEvents,
                                onShareReport = {
                                    val pkgVersion = runCatching {
                                        packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
                                    }.getOrDefault("unknown")
                                    val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
                                    val reportText = appContainer.diagnosticLogger.formatShareableReport(
                                        events = diagnosticEvents,
                                        appVersion = pkgVersion,
                                        androidSdk = Build.VERSION.SDK_INT,
                                        primaryAbi = abi
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Social Video Downloader Diagnostics")
                                        putExtra(Intent.EXTRA_TEXT, reportText)
                                    }
                                    runCatching {
                                        startActivity(Intent.createChooser(shareIntent, shareReportChooserTitle))
                                    }
                                },
                                onClearLogs = {
                                    scope.launch {
                                        appContainer.diagnosticLogger.clearAll()
                                        snackbarHostState.showSnackbar(logsClearedMsg)
                                    }
                                },
                                onDismiss = { showDiagReportSheet = false }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(DownloadNotificationHelper.EXTRA_OPEN_DOWNLOADS_TAB, false)) {
            openDownloadsTabRequest = true
        }
        intent.getStringExtra(EXTRA_PREFILL_URL)?.takeIf { it.isNotBlank() }?.let { prefill ->
            pendingPrefillUrl = prefill
        }
        extractSharedText(intent)?.let { shared ->
            pendingSharedText = shared
        }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val mime = intent.type
        if (mime != null && !mime.startsWith("text/", ignoreCase = true)) return null
        val extraText = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (!extraText.isNullOrBlank()) return extraText
        val clipText = intent.clipData
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
        if (!clipText.isNullOrBlank()) return clipText
        return intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
    }

    companion object {
        const val EXTRA_PREFILL_URL = "com.smarttech.socialvideodownloader.EXTRA_PREFILL_URL"
    }
}

@Composable
private fun navTabLabel(tab: RootTab): String {
    return when (tab) {
        RootTab.HOME -> stringResource(R.string.nav_home)
        RootTab.DOWNLOADS -> stringResource(R.string.nav_downloads)
        RootTab.LIBRARY -> stringResource(R.string.nav_library)
        RootTab.FAVORITES -> stringResource(R.string.nav_favorites)
    }
}

@Composable
private fun NavTabIcon(
    tab: RootTab,
    selected: Boolean,
    downloadsBadge: Int
) {
    when (tab) {
        RootTab.HOME -> Icon(
            if (selected) Icons.Rounded.Home else Icons.Outlined.Home,
            contentDescription = null
        )
        RootTab.DOWNLOADS -> BadgedBox(
            badge = {
                if (downloadsBadge > 0) {
                    Badge { Text(downloadsBadge.toString()) }
                }
            }
        ) {
            Icon(
                if (selected) Icons.Rounded.Download else Icons.Outlined.Download,
                contentDescription = null
            )
        }
        RootTab.LIBRARY -> Icon(
            if (selected) Icons.Rounded.VideoLibrary else Icons.Outlined.VideoLibrary,
            contentDescription = null
        )
        RootTab.FAVORITES -> Icon(
            if (selected) Icons.Rounded.Star else Icons.Outlined.StarOutline,
            contentDescription = null
        )
    }
}
