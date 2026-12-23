package com.smarttech.socialvideodownloader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.DownloadTask
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.utils.FilenameSanitizer
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadProgressSheet(
    task: DownloadTask,
    onPause: (String) -> Unit,
    onResumeOrRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onOpenFile: (DownloadTask) -> Unit,
    onShareFile: (DownloadTask) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val percent = task.progressPercent.coerceIn(0f, 100f)
    val downloadedLabel = MetadataFormatters.formatFileSize(task.downloadedBytes) ?: "0 B"
    val totalLabel = MetadataFormatters.formatFileSize(task.totalBytes)
        ?: stringResource(R.string.label_size_unavailable)
    val speedLabel = FilenameSanitizer.formatSpeed(task.speedBytesPerSec)
    val etaLabel = FilenameSanitizer.formatEta(task.etaSeconds)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
                .testTag("download_progress_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Thumbnail preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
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
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        )
                    }
                }
            }

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DownloadStatusBadge(status = task.status)
                Text(
                    text = "${percent.roundToInt()}%",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (task.status == DownloadStatus.PREPARING || task.status == DownloadStatus.MERGING) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            } else {
                LinearProgressIndicator(
                    progress = { percent / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = if (task.status == DownloadStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }

            // Metrics Grid
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailRow(
                        label = stringResource(R.string.detail_size),
                        value = "$downloadedLabel / $totalLabel"
                    )
                    if (speedLabel != null) {
                        DetailRow(
                            label = stringResource(R.string.label_speed, "").trim(),
                            value = speedLabel
                        )
                    }
                    if (etaLabel != null) {
                        DetailRow(
                            label = stringResource(R.string.label_eta, "").trim(),
                            value = etaLabel
                        )
                    }
                    if (task.status == DownloadStatus.QUEUED) {
                        DetailRow(
                            label = stringResource(R.string.status_queued),
                            value = stringResource(R.string.label_queue_pos, task.queuePosition)
                        )
                    }
                }
            }

            // Controls row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (task.status) {
                    DownloadStatus.COMPLETED -> {
                        Button(
                            onClick = { onOpenFile(task) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_open))
                        }
                        OutlinedButton(
                            onClick = { onShareFile(task) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_share))
                        }
                    }
                    DownloadStatus.PREPARING, DownloadStatus.DOWNLOADING -> {
                        OutlinedButton(
                            onClick = { onPause(task.taskId) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_pause))
                        }
                        Button(
                            onClick = { onCancel(task.taskId) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Cancel, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_cancel))
                        }
                    }
                    DownloadStatus.MERGING -> {
                        Button(
                            onClick = { onCancel(task.taskId) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Cancel, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_cancel))
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                        if (task.sourceUrl.isNotBlank()) {
                            Button(
                                onClick = { onResumeOrRetry(task.taskId) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(
                                    if (task.status == DownloadStatus.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Refresh,
                                    null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (task.status == DownloadStatus.PAUSED) R.string.action_resume else R.string.action_retry
                                    )
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { onCancel(task.taskId) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(text = stringResource(R.string.action_close))
                        }
                    }
                    DownloadStatus.QUEUED -> {
                        OutlinedButton(
                            onClick = { onPause(task.taskId) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_pause))
                        }
                        Button(
                            onClick = { onCancel(task.taskId) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Cancel, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FileDetailsDialog(
    task: DownloadTask,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.dialog_file_details_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow(
                    label = stringResource(R.string.detail_filename),
                    value = task.outputDisplayName ?: task.title
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DetailRow(
                    label = stringResource(R.string.detail_size),
                    value = MetadataFormatters.formatFileSize(task.outputSizeBytes)
                        ?: stringResource(R.string.label_size_unavailable)
                )
                DetailRow(
                    label = stringResource(R.string.detail_mime),
                    value = task.outputMimeType ?: task.targetContainer
                )
                DetailRow(
                    label = stringResource(R.string.detail_platform),
                    value = task.extractor
                )
                DetailRow(
                    label = stringResource(R.string.detail_resolution),
                    value = "${task.resolutionLabel ?: "-"} · ${task.targetContainer.uppercase()}"
                )
                DetailRow(
                    label = stringResource(R.string.detail_destination),
                    value = if (task.destination == MediaDestination.MUSIC) {
                        stringResource(R.string.opt_dest_music)
                    } else {
                        stringResource(R.string.opt_dest_movies)
                    }
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onShare) { Text(stringResource(R.string.action_share)) }
                Button(onClick = onOpen) { Text(stringResource(R.string.action_open)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

@Composable
fun DeleteDownloadDialog(
    task: DownloadTask,
    onDeleteRecordOnly: () -> Unit,
    onDeleteWithFile: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.dialog_delete_title)) },
        text = { Text(text = stringResource(R.string.dialog_delete_message)) },
        confirmButton = {
            if (task.outputUri != null) {
                Button(
                    onClick = onDeleteWithFile,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(text = stringResource(R.string.action_delete_with_file))
                }
            } else {
                Button(
                    onClick = onDeleteRecordOnly,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(text = stringResource(R.string.action_delete))
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (task.outputUri != null) {
                    TextButton(onClick = onDeleteRecordOnly) {
                        Text(text = stringResource(R.string.action_delete_record_only))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
