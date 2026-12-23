package com.smarttech.socialvideodownloader.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.domain.model.DownloadsSubTab
import com.smarttech.socialvideodownloader.ui.components.DeleteDownloadDialog
import com.smarttech.socialvideodownloader.ui.components.DownloadProgressSheet
import com.smarttech.socialvideodownloader.ui.components.DownloadStatusBadge
import com.smarttech.socialvideodownloader.ui.components.FileDetailsDialog
import com.smarttech.socialvideodownloader.ui.components.TopSettingsButton
import com.smarttech.socialvideodownloader.ui.components.downloadErrorMessage
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.ui.viewmodel.DownloadFilter
import com.smarttech.socialvideodownloader.ui.viewmodel.DownloadUiState
import com.smarttech.socialvideodownloader.utils.FilenameSanitizer
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    uiState: DownloadUiState,
    onSelectFilter: (DownloadFilter) -> Unit,
    onSetConcurrency: (Int) -> Unit,
    onPause: (String) -> Unit,
    onResumeOrRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onOpenProgress: (String) -> Unit,
    onDismissProgress: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onDismissDetails: () -> Unit,
    onRequestDelete: (String) -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: (String, Boolean) -> Unit,
    onClearFailed: () -> Unit,
    onOpenFile: (DownloadTask) -> Unit,
    onShareFile: (DownloadTask) -> Unit,
    onOpenSettings: () -> Unit,
    activeSubTab: DownloadsSubTab = DownloadsSubTab.QUEUE,
    onSelectSubTab: (DownloadsSubTab) -> Unit = {},
    historyContent: (@Composable () -> Unit)? = null
) {
    val hasFailedOrCancelled = uiState.allTasks.any {
        it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Text(
                        text = stringResource(R.string.downloads_title),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                },
                actions = {
                    if (activeSubTab == DownloadsSubTab.QUEUE && hasFailedOrCancelled) {
                        TextButton(onClick = onClearFailed) {
                            Text(text = stringResource(R.string.action_clear_failed))
                        }
                    }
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
                        color = primaryGlow.copy(alpha = 0.06f),
                        radius = size.minDimension * 0.65f,
                        center = Offset(x = size.width * 0.1f, y = size.height * 0.02f)
                    )
                    drawCircle(
                        color = tertiaryGlow.copy(alpha = 0.05f),
                        radius = size.minDimension * 0.45f,
                        center = Offset(x = size.width * 0.94f, y = size.height * 0.35f)
                    )
                }
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 880.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (historyContent != null) {
                    PrimaryTabRow(
                        selectedTabIndex = activeSubTab.ordinal
                    ) {
                        Tab(
                            selected = activeSubTab == DownloadsSubTab.QUEUE,
                            onClick = { onSelectSubTab(DownloadsSubTab.QUEUE) },
                            text = { Text(stringResource(R.string.downloads_subtab_queue)) },
                            modifier = Modifier.testTag("downloads_subtab_queue")
                        )
                        Tab(
                            selected = activeSubTab == DownloadsSubTab.HISTORY,
                            onClick = { onSelectSubTab(DownloadsSubTab.HISTORY) },
                            text = { Text(stringResource(R.string.downloads_subtab_history)) },
                            modifier = Modifier.testTag("downloads_subtab_history")
                        )
                    }
                }

                if (historyContent != null && activeSubTab == DownloadsSubTab.HISTORY) {
                    Box(modifier = Modifier.weight(1f)) {
                        historyContent()
                    }
                } else {
                    // Filter chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.activeFilter == DownloadFilter.ALL,
                            onClick = { onSelectFilter(DownloadFilter.ALL) },
                            label = { Text(stringResource(R.string.filter_all)) },
                            modifier = Modifier.testTag("dl_filter_all")
                        )
                        FilterChip(
                            selected = uiState.activeFilter == DownloadFilter.ACTIVE,
                            onClick = { onSelectFilter(DownloadFilter.ACTIVE) },
                            label = { Text(stringResource(R.string.filter_active)) },
                            modifier = Modifier.testTag("dl_filter_active")
                        )
                        FilterChip(
                            selected = uiState.activeFilter == DownloadFilter.QUEUED,
                            onClick = { onSelectFilter(DownloadFilter.QUEUED) },
                            label = { Text(stringResource(R.string.filter_queued)) },
                            modifier = Modifier.testTag("dl_filter_queued")
                        )
                        FilterChip(
                            selected = uiState.activeFilter == DownloadFilter.COMPLETED,
                            onClick = { onSelectFilter(DownloadFilter.COMPLETED) },
                            label = { Text(stringResource(R.string.filter_completed)) },
                            modifier = Modifier.testTag("dl_filter_completed")
                        )
                        FilterChip(
                            selected = uiState.activeFilter == DownloadFilter.FAILED,
                            onClick = { onSelectFilter(DownloadFilter.FAILED) },
                            label = { Text(stringResource(R.string.filter_failed)) },
                            modifier = Modifier.testTag("dl_filter_failed")
                        )
                    }

                    // Concurrency control bar (1 default, configurable 1..3)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_concurrency),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1, 2, 3).forEach { limit ->
                                    FilterChip(
                                        selected = uiState.maxConcurrentDownloads == limit,
                                        onClick = { onSetConcurrency(limit) },
                                        label = {
                                            Text(
                                                text = limit.toString(),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = JetBrainsMonoFamily
                                                )
                                            )
                                        },
                                        modifier = Modifier.testTag("concurrency_chip_$limit")
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.filteredTasks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DownloadDone,
                                    contentDescription = null,
                                    modifier = Modifier.size(52.dp),
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                )
                                Text(
                                    text = stringResource(R.string.downloads_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.downloads_empty_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = uiState.filteredTasks,
                                key = { it.taskId }
                            ) { task ->
                                DownloadTaskCard(
                                    task = task,
                                    onCardClick = { onOpenProgress(task.taskId) },
                                    onPause = { onPause(task.taskId) },
                                    onResumeOrRetry = { onResumeOrRetry(task.taskId) },
                                    onCancel = { onCancel(task.taskId) },
                                    onOpenFile = { onOpenFile(task) },
                                    onShareFile = { onShareFile(task) },
                                    onDetails = { onOpenDetails(task.taskId) },
                                    onDelete = { onRequestDelete(task.taskId) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.selectedProgressTask?.let { task ->
        DownloadProgressSheet(
            task = task,
            onPause = onPause,
            onResumeOrRetry = onResumeOrRetry,
            onCancel = onCancel,
            onOpenFile = onOpenFile,
            onShareFile = onShareFile,
            onDismiss = onDismissProgress
        )
    }

    uiState.selectedDetailsTask?.let { task ->
        FileDetailsDialog(
            task = task,
            onOpen = { onOpenFile(task) },
            onShare = { onShareFile(task) },
            onDismiss = onDismissDetails
        )
    }

    uiState.pendingDeleteTask?.let { task ->
        DeleteDownloadDialog(
            task = task,
            onDeleteRecordOnly = { onConfirmDelete(task.taskId, false) },
            onDeleteWithFile = { onConfirmDelete(task.taskId, true) },
            onDismiss = onDismissDelete
        )
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTask,
    onCardClick: () -> Unit,
    onPause: () -> Unit,
    onResumeOrRetry: () -> Unit,
    onCancel: () -> Unit,
    onOpenFile: () -> Unit,
    onShareFile: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val percent = task.progressPercent.coerceIn(0f, 100f)
    val downloadedLabel = MetadataFormatters.formatFileSize(task.downloadedBytes) ?: "0 B"
    val totalLabel = MetadataFormatters.formatFileSize(task.totalBytes ?: task.outputSizeBytes)
    val speedLabel = FilenameSanitizer.formatSpeed(task.speedBytesPerSec)
    val etaLabel = FilenameSanitizer.formatEta(task.etaSeconds)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick)
            .testTag("download_card_${task.taskId}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 84.dp, height = 56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (!task.thumbnailUrl.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(task.thumbnailUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = stringResource(R.string.cd_video_thumbnail),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = task.outputDisplayName ?: task.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DownloadStatusBadge(status = task.status)
                        Text(
                            text = "${task.resolutionLabel ?: ""} ${task.targetContainer.uppercase()}".trim(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            if (task.status == DownloadStatus.PREPARING ||
                task.status == DownloadStatus.DOWNLOADING ||
                task.status == DownloadStatus.MERGING ||
                task.status == DownloadStatus.PAUSED
            ) {
                if (task.status == DownloadStatus.PREPARING || task.status == DownloadStatus.MERGING) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val metrics = buildString {
                        append(downloadedLabel)
                        if (totalLabel != null) append(" / $totalLabel")
                        if (speedLabel != null) append(" · $speedLabel")
                        if (etaLabel != null) append(" · $etaLabel")
                    }
                    Text(
                        text = metrics,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${percent.roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else if (task.status == DownloadStatus.QUEUED) {
                Text(
                    text = stringResource(R.string.label_queue_pos, task.queuePosition),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (task.status == DownloadStatus.FAILED && task.errorCode != null) {
                Text(
                    text = downloadErrorMessage(task.errorCode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (task.status == DownloadStatus.COMPLETED) {
                Text(
                    text = totalLabel ?: stringResource(R.string.label_size_unavailable),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Action row (48dp accessible IconButtons)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (task.status) {
                    DownloadStatus.COMPLETED -> {
                        IconButton(onClick = onOpenFile) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = stringResource(R.string.action_open))
                        }
                        IconButton(onClick = onShareFile) {
                            Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                        }
                        IconButton(onClick = onDetails) {
                            Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.action_details))
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    DownloadStatus.PREPARING, DownloadStatus.DOWNLOADING -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause))
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                Icons.Rounded.Cancel,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    DownloadStatus.MERGING -> {
                        IconButton(onClick = onCancel) {
                            Icon(
                                Icons.Rounded.Cancel,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    DownloadStatus.QUEUED -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause))
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                Icons.Rounded.Cancel,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        IconButton(onClick = onResumeOrRetry) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.action_resume),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                        if (task.sourceUrl.isNotBlank()) {
                            IconButton(onClick = onResumeOrRetry) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_retry),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}
