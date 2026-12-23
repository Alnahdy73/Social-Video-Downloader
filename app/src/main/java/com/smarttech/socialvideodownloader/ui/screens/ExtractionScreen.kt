package com.smarttech.socialvideodownloader.ui.screens

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.FFmpegStatus
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.downloader.engine.DownloadFormatPlanner
import com.smarttech.socialvideodownloader.ui.components.DownloadOptionsSheet
import com.smarttech.socialvideodownloader.ui.components.EngineDiagnosticsSheet
import com.smarttech.socialvideodownloader.ui.components.ErrorExtractionCard
import com.smarttech.socialvideodownloader.ui.components.FormatListSection
import com.smarttech.socialvideodownloader.ui.components.GradientAppBadge
import com.smarttech.socialvideodownloader.ui.components.LoadingExtractionCard
import com.smarttech.socialvideodownloader.ui.components.RecentDownloadsSection
import com.smarttech.socialvideodownloader.ui.components.TopSettingsButton
import com.smarttech.socialvideodownloader.ui.components.UrlInputCard
import com.smarttech.socialvideodownloader.ui.components.VideoMetadataCard
import com.smarttech.socialvideodownloader.ui.components.VideoQuickActionsBar
import com.smarttech.socialvideodownloader.ui.state.ExtractionScreenState
import com.smarttech.socialvideodownloader.ui.viewmodel.ExtractionViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtractionScreen(
    viewModel: ExtractionViewModel,
    ffmpegStatus: FFmpegStatus,
    onEnqueueDownload: (DownloadRequestSpec) -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshFFmpegStatus: () -> Unit = {},
    recentDownloads: List<LibraryMediaItem> = emptyList(),
    totalCompletedCount: Int = 0,
    onViewAllDownloads: () -> Unit = {},
    onPlayRecent: (LibraryMediaItem) -> Unit = {},
    onShareRecent: (LibraryMediaItem) -> Unit = {},
    onDeleteRecent: (LibraryMediaItem) -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardEmptyMessage = stringResource(R.string.clipboard_empty)

    var showDownloadOptionsSheet by remember { mutableStateOf(false) }
    var showAllFormats by remember { mutableStateOf(false) }
    var pendingDownloadSpec by remember { mutableStateOf<DownloadRequestSpec?>(null) }

    // Reset expanded format list whenever a new video finishes extracting
    val activeVideoKey = (uiState.screenState as? ExtractionScreenState.Success)?.videoInfo?.title
    LaunchedEffect(activeVideoKey) {
        showAllFormats = false
    }

    LaunchedEffect(uiState.openDownloadSheetOnSuccess, uiState.screenState, uiState.currentSelection) {
        if (uiState.openDownloadSheetOnSuccess &&
            uiState.screenState is ExtractionScreenState.Success &&
            uiState.currentSelection != null
        ) {
            onRefreshFFmpegStatus()
            showDownloadOptionsSheet = true
            viewModel.consumeAutoOpenDownloadSheet()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingDownloadSpec?.let { spec ->
            onEnqueueDownload(spec)
            pendingDownloadSpec = null
        }
    }

    val startDownloadWithPermissionCheck: (DownloadRequestSpec) -> Unit = { spec ->
        showDownloadOptionsSheet = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownloadSpec = spec
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onEnqueueDownload(spec)
        }
    }

    val handlePasteFromClipboard: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        val hasText = clip != null &&
            clip.itemCount > 0 &&
            (clipboard.primaryClipDescription?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                clipboard.primaryClipDescription?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true ||
                clip.getItemAt(0).text != null)
        val pasted = if (hasText) clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim() else null
        if (!pasted.isNullOrEmpty()) {
            viewModel.onPasteUrl(pasted)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(clipboardEmptyMessage)
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GradientAppBadge(size = 36.dp, cornerRadius = 11.dp, iconSize = 19.dp)
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.home_tagline_minimal),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    TopSettingsButton(onClick = onOpenSettings)
                }
            )
        }
    ) { innerPadding ->
        val primaryGlow = MaterialTheme.colorScheme.primary
        val tertiaryGlow = MaterialTheme.colorScheme.tertiary
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        color = primaryGlow.copy(alpha = 0.08f),
                        radius = size.minDimension * 0.72f,
                        center = Offset(x = size.width * 0.12f, y = size.height * 0.02f)
                    )
                    drawCircle(
                        color = tertiaryGlow.copy(alpha = 0.06f),
                        radius = size.minDimension * 0.52f,
                        center = Offset(x = size.width * 0.96f, y = size.height * 0.36f)
                    )
                }
                .padding(innerPadding)
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                val isWideScreen = maxWidth >= 720.dp
                val scrollState = rememberScrollState()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = if (isWideScreen) 1040.dp else 620.dp)
                        .verticalScroll(scrollState)
                        .padding(
                            PaddingValues(
                                horizontal = if (isWideScreen) 24.dp else 16.dp,
                                vertical = 12.dp
                            )
                        ),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Clean hero URL input box with Paste + Analyze buttons
                    UrlInputCard(
                        urlInput = uiState.urlInput,
                        isLoading = uiState.screenState is ExtractionScreenState.Loading,
                        hasInlineError = uiState.inlineUrlError,
                        onUrlChanged = viewModel::onUrlChanged,
                        onPasteClick = handlePasteFromClipboard,
                        onClearClick = viewModel::onClearUrl,
                        onAnalyzeClick = viewModel::onAnalyzeClick,
                        onCancelClick = viewModel::onCancelExtraction
                    )

                    when (val state = uiState.screenState) {
                        ExtractionScreenState.Idle -> {
                            // First open shows clean ordered previous downloads rows directly
                            RecentDownloadsSection(
                                recentItems = recentDownloads,
                                totalCompletedCount = totalCompletedCount,
                                onViewAll = onViewAllDownloads,
                                onPlay = onPlayRecent,
                                onShare = onShareRecent,
                                onDelete = onDeleteRecent
                            )
                        }

                        ExtractionScreenState.Loading -> LoadingExtractionCard(
                            onCancelClick = viewModel::onCancelExtraction
                        )

                        is ExtractionScreenState.Error -> ErrorExtractionCard(
                            errorCode = state.code,
                            technicalDetail = state.technicalDetail,
                            retryable = state.retryable,
                            onRetryClick = viewModel::onAnalyzeClick
                        )

                        is ExtractionScreenState.Success -> {
                            val sourceUrl = uiState.urlInput.trim()
                            val videoSpec = remember(sourceUrl, state.videoInfo, ffmpegStatus.available) {
                                DownloadFormatPlanner.buildQuickVideoSpec(
                                    sourceUrl = sourceUrl,
                                    videoInfo = state.videoInfo,
                                    ffmpegAvailable = ffmpegStatus.available
                                )
                            }
                            val audioSpec = remember(sourceUrl, state.videoInfo, ffmpegStatus.available) {
                                DownloadFormatPlanner.buildQuickAudioSpec(
                                    sourceUrl = sourceUrl,
                                    videoInfo = state.videoInfo,
                                    ffmpegAvailable = ffmpegStatus.available
                                )
                            }
                            val watermarkSpec = remember(sourceUrl, state.videoInfo, ffmpegStatus.available) {
                                DownloadFormatPlanner.buildQuickWatermarkSpec(
                                    sourceUrl = sourceUrl,
                                    videoInfo = state.videoInfo,
                                    ffmpegAvailable = ffmpegStatus.available
                                )
                            }

                            if (isWideScreen) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(0.52f),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        VideoMetadataCard(videoInfo = state.videoInfo)
                                        VideoQuickActionsBar(
                                            videoSpec = videoSpec,
                                            audioSpec = audioSpec,
                                            watermarkSpec = watermarkSpec,
                                            onDownloadClick = { spec ->
                                                onRefreshFFmpegStatus()
                                                startDownloadWithPermissionCheck(spec)
                                            }
                                        )
                                    }
                                    FormatListSection(
                                        videoInfo = state.videoInfo,
                                        activeCategory = uiState.activeCategory,
                                        selectedVideoFormat = uiState.selectedVideoFormat,
                                        selectedAudioFormat = uiState.selectedAudioFormat,
                                        currentSelection = uiState.currentSelection,
                                        onSelectCategory = viewModel::onSelectCategory,
                                        onSelectFormat = viewModel::onSelectFormat,
                                        onClearSelection = viewModel::onClearSelection,
                                        onOpenDownloadOptions = {
                                            onRefreshFFmpegStatus()
                                            showDownloadOptionsSheet = true
                                        },
                                        modifier = Modifier.weight(0.48f)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    VideoMetadataCard(videoInfo = state.videoInfo)

                                    VideoQuickActionsBar(
                                        videoSpec = videoSpec,
                                        audioSpec = audioSpec,
                                        watermarkSpec = watermarkSpec,
                                        onDownloadClick = { spec ->
                                            onRefreshFFmpegStatus()
                                            startDownloadWithPermissionCheck(spec)
                                        }
                                    )

                                    // Collapsible advanced quality selector
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showAllFormats = !showAllFormats }
                                            .testTag("toggle_more_formats_button"),
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Tune,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = if (showAllFormats) {
                                                        stringResource(R.string.label_hide_formats)
                                                    } else {
                                                        stringResource(
                                                            R.string.label_more_formats,
                                                            state.videoInfo.formats.size
                                                        )
                                                    },
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Icon(
                                                imageVector = if (showAllFormats) {
                                                    Icons.Rounded.KeyboardArrowUp
                                                } else {
                                                    Icons.Rounded.KeyboardArrowDown
                                                },
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = showAllFormats,
                                        enter = fadeIn() + expandVertically(),
                                        exit = fadeOut() + shrinkVertically()
                                    ) {
                                        FormatListSection(
                                            videoInfo = state.videoInfo,
                                            activeCategory = uiState.activeCategory,
                                            selectedVideoFormat = uiState.selectedVideoFormat,
                                            selectedAudioFormat = uiState.selectedAudioFormat,
                                            currentSelection = uiState.currentSelection,
                                            onSelectCategory = viewModel::onSelectCategory,
                                            onSelectFormat = viewModel::onSelectFormat,
                                            onClearSelection = viewModel::onClearSelection,
                                            onOpenDownloadOptions = {
                                                onRefreshFFmpegStatus()
                                                showDownloadOptionsSheet = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Keep previous downloads visible below video results too if user has history
                    if (uiState.screenState !is ExtractionScreenState.Idle && recentDownloads.isNotEmpty()) {
                        RecentDownloadsSection(
                            recentItems = recentDownloads,
                            totalCompletedCount = totalCompletedCount,
                            onViewAll = onViewAllDownloads,
                            onPlay = onPlayRecent,
                            onShare = onShareRecent,
                            onDelete = onDeleteRecent
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (uiState.showDiagnosticsSheet) {
        EngineDiagnosticsSheet(
            status = uiState.engineStatus,
            ffmpegStatus = ffmpegStatus,
            onDismiss = viewModel::onDismissDiagnosticsSheet
        )
    }

    val successState = uiState.screenState as? ExtractionScreenState.Success
    val currentSelection = uiState.currentSelection
    if (showDownloadOptionsSheet && successState != null && currentSelection != null) {
        DownloadOptionsSheet(
            sourceUrl = uiState.urlInput.trim(),
            videoInfo = successState.videoInfo,
            selection = currentSelection,
            ffmpegStatus = ffmpegStatus,
            onStartDownload = startDownloadWithPermissionCheck,
            onDismiss = { showDownloadOptionsSheet = false }
        )
    }
}
