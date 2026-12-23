package com.smarttech.socialvideodownloader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.ui.viewmodel.DeleteConfirmationRequest
import com.smarttech.socialvideodownloader.utils.MetadataFormatters

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaFileDetailsSheet(
    item: LibraryMediaItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDeleteFile: () -> Unit,
    onRemoveHistoryOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaThumbnailBox(
                    item = item,
                    modifier = Modifier
                        .width(96.dp)
                        .height(64.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dialog_file_details_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DownloadStatusBadge(status = item.downloadStatus)
                        if (item.isMissing) {
                            MissingFileBadge()
                        }
                    }
                }
            }

            HorizontalDivider()

            DetailFieldRow(label = stringResource(R.string.detail_title), value = item.title)
            DetailFieldRow(
                label = stringResource(R.string.detail_filename),
                value = item.fileName ?: "—",
                mono = true
            )
            DetailFieldRow(
                label = stringResource(R.string.detail_size),
                value = MetadataFormatters.formatFileSize(item.fileSize)
                    ?: stringResource(R.string.label_size_unavailable),
                mono = true
            )
            DetailFieldRow(
                label = stringResource(R.string.detail_duration),
                value = MetadataFormatters.formatDuration(item.duration) ?: "—",
                mono = true
            )
            DetailFieldRow(
                label = stringResource(R.string.detail_resolution),
                value = listOfNotNull(
                    item.resolution,
                    item.fileExtension.uppercase()
                ).joinToString(" · "),
                mono = true
            )
            DetailFieldRow(
                label = stringResource(R.string.detail_date),
                value = formatShortDate(item.downloadDate)
            )
            DetailFieldRow(
                label = stringResource(R.string.detail_destination),
                value = when (item.destination) {
                    MediaDestination.MOVIES -> stringResource(R.string.opt_dest_movies)
                    MediaDestination.MUSIC -> stringResource(R.string.opt_dest_music)
                }
            )
            DetailFieldRow(
                label = stringResource(R.string.detail_platform),
                value = item.platformName
            )

            HorizontalDivider()

            if (item.canPlayLocally) {
                Button(
                    onClick = onPlay,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("details_play_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_play))
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("details_favorite_button")
                ) {
                    Icon(
                        imageVector = if (item.isFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (item.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite
                        )
                    )
                }

                if (item.isCompleted && !item.isMissing) {
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("details_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_share))
                    }
                    OutlinedButton(
                        onClick = onRename,
                        modifier = Modifier.testTag("details_rename_button")
                    ) {
                        Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_rename))
                    }
                }

                OutlinedButton(
                    onClick = onRemoveHistoryOnly,
                    modifier = Modifier.testTag("details_remove_history_button")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_remove_history))
                }

                if (item.isCompleted && !item.isMissing) {
                    OutlinedButton(
                        onClick = onDeleteFile,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.testTag("details_delete_file_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_delete_file))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailFieldRow(
    label: String,
    value: String,
    mono: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun RenameMediaDialog(
    item: LibraryMediaItem,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember(item.id) { mutableStateOf(item.title) }
    val trimmed = input.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.dialog_rename_label)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_input_field")
                )
                Text(
                    text = stringResource(R.string.dialog_rename_helper),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty() && trimmed != item.title,
                modifier = Modifier.testTag("rename_confirm_button")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun DeleteMediaConfirmDialog(
    request: DeleteConfirmationRequest,
    onRemoveRecordOnly: () -> Unit,
    onDeletePermanently: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (request.isBatch) {
                    stringResource(R.string.dialog_delete_media_batch_title, request.items.size)
                } else {
                    stringResource(R.string.dialog_delete_media_title)
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!request.isBatch) {
                    Text(
                        text = request.items.first().title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = stringResource(R.string.dialog_delete_media_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            if (request.hasPhysicalFiles) {
                Button(
                    onClick = onDeletePermanently,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_permanently")
                ) {
                    Text(stringResource(R.string.action_delete_permanently))
                }
            } else {
                Button(
                    onClick = onRemoveRecordOnly,
                    modifier = Modifier.testTag("confirm_remove_record_only")
                ) {
                    Text(stringResource(R.string.action_remove_record_only))
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                if (request.hasPhysicalFiles) {
                    TextButton(
                        onClick = onRemoveRecordOnly,
                        modifier = Modifier.testTag("confirm_remove_record_only")
                    ) {
                        Text(stringResource(R.string.action_remove_record_only))
                    }
                }
            }
        }
    )
}

@Composable
fun ClearCompletedHistoryDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_clear_history_title)) },
        text = { Text(stringResource(R.string.dialog_clear_history_message)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_clear_history_button")
            ) {
                Text(stringResource(R.string.action_confirm_clear_history))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
