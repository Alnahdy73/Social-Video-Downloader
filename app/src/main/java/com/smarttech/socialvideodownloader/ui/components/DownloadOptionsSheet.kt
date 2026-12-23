package com.smarttech.socialvideodownloader.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.FFmpegStatus
import com.smarttech.socialvideodownloader.domain.model.FormatSelection
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.downloader.engine.DownloadFormatPlanner
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.ui.theme.LocalSemanticColors
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadOptionsSheet(
    sourceUrl: String,
    videoInfo: VideoInfo,
    selection: FormatSelection,
    ffmpegStatus: FFmpegStatus,
    onStartDownload: (DownloadRequestSpec) -> Unit,
    onDismiss: () -> Unit
) {
    val semanticColors = LocalSemanticColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val mode = when (selection) {
        is FormatSelection.ProgressiveVideo -> DownloadFormatMode.PROGRESSIVE
        is FormatSelection.VideoWithAudioPair -> DownloadFormatMode.VIDEO_AUDIO_PAIR
        is FormatSelection.AudioOnly -> DownloadFormatMode.AUDIO_ONLY
    }

    val primaryFormat = when (selection) {
        is FormatSelection.ProgressiveVideo -> selection.video
        is FormatSelection.VideoWithAudioPair -> selection.video
        is FormatSelection.AudioOnly -> selection.audio
    }

    val containerOptions = remember(mode, primaryFormat.ext) {
        when (mode) {
            DownloadFormatMode.AUDIO_ONLY -> {
                if (ffmpegStatus.available) listOf("m4a", "mp3")
                else listOf(primaryFormat.ext.lowercase(Locale.US))
            }
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> listOf("mp4", "webm")
            DownloadFormatMode.PROGRESSIVE -> listOf(primaryFormat.ext.lowercase(Locale.US))
        }.distinct()
    }

    var selectedContainer by remember(mode, primaryFormat.formatId) {
        val default = when (mode) {
            DownloadFormatMode.AUDIO_ONLY -> if ("m4a" in containerOptions) "m4a" else containerOptions.first()
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> if (primaryFormat.ext.equals("webm", true)) "webm" else "mp4"
            DownloadFormatMode.PROGRESSIVE -> containerOptions.first()
        }
        mutableStateOf(default)
    }

    var selectedDestination by remember(mode) {
        mutableStateOf(DownloadFormatPlanner.defaultDestinationFor(mode))
    }

    val effectivePairedAudio = remember(selection, selectedContainer, videoInfo) {
        when (selection) {
            is FormatSelection.VideoWithAudioPair -> {
                selection.audio ?: DownloadFormatPlanner.suggestBestAudioFormat(videoInfo, selectedContainer)
            }
            else -> null
        }
    }

    val needsFfmpegForMerge = mode == DownloadFormatMode.VIDEO_AUDIO_PAIR
    val canProceed = !needsFfmpegForMerge || (ffmpegStatus.available && effectivePairedAudio != null)

    val estimatedTotalBytes = remember(primaryFormat, effectivePairedAudio, mode) {
        when (mode) {
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> {
                val v = primaryFormat.filesizeBytes
                val a = effectivePairedAudio?.filesizeBytes
                if (v != null && a != null) v + a else v ?: a
            }
            else -> primaryFormat.filesizeBytes
        }
    }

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
                .testTag("download_options_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.sheet_download_options_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Summary pill
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = videoInfo.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val qualityLabel = if (mode == DownloadFormatMode.AUDIO_ONLY) {
                        MetadataFormatters.formatBitrate(primaryFormat.abrKbps ?: primaryFormat.tbrKbps)
                            ?: primaryFormat.formatNote
                            ?: primaryFormat.ext.uppercase(Locale.US)
                    } else {
                        MetadataFormatters.formatResolution(primaryFormat)
                            ?: stringResource(R.string.label_resolution_unavailable)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = qualityLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                        val sizeText = MetadataFormatters.formatFileSize(estimatedTotalBytes)
                            ?: stringResource(R.string.label_size_unavailable)
                        Text(
                            text = "${stringResource(R.string.opt_estimated_size)}: $sizeText",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Paired audio info for Video-Only FFmpeg merge
            if (mode == DownloadFormatMode.VIDEO_AUDIO_PAIR) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (effectivePairedAudio != null) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    } else {
                        semanticColors.warningContainer
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MergeType,
                            contentDescription = null,
                            tint = if (effectivePairedAudio != null) MaterialTheme.colorScheme.secondary else semanticColors.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.opt_paired_audio_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (effectivePairedAudio != null) {
                                    val rate = MetadataFormatters.formatBitrate(
                                        effectivePairedAudio.abrKbps ?: effectivePairedAudio.tbrKbps
                                    ) ?: effectivePairedAudio.formatId
                                    "${effectivePairedAudio.ext.uppercase(Locale.US)} · $rate (ID ${effectivePairedAudio.formatId})"
                                } else {
                                    stringResource(R.string.opt_auto_audio_none)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily)
                            )
                        }
                    }
                }
            }

            // Container Selection
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.opt_container_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    containerOptions.forEach { ext ->
                        FilterChip(
                            selected = selectedContainer == ext,
                            onClick = { selectedContainer = ext },
                            label = {
                                Text(
                                    text = ext.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = JetBrainsMonoFamily
                                    )
                                )
                            },
                            modifier = Modifier.testTag("container_chip_$ext")
                        )
                    }
                }
            }

            // Destination Selection
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.opt_destination_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedDestination == MediaDestination.MOVIES,
                        onClick = { selectedDestination = MediaDestination.MOVIES },
                        enabled = mode != DownloadFormatMode.AUDIO_ONLY,
                        leadingIcon = {
                            Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(text = stringResource(R.string.opt_dest_movies), maxLines = 1) }
                    )
                    FilterChip(
                        selected = selectedDestination == MediaDestination.MUSIC,
                        onClick = { selectedDestination = MediaDestination.MUSIC },
                        leadingIcon = {
                            Icon(Icons.Rounded.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(text = stringResource(R.string.opt_dest_music), maxLines = 1) }
                    )
                }
            }

            // FFmpeg status indicator when muxing/converting
            if (mode == DownloadFormatMode.VIDEO_AUDIO_PAIR || mode == DownloadFormatMode.AUDIO_ONLY) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (ffmpegStatus.available) {
                        semanticColors.successContainer.copy(alpha = 0.7f)
                    } else {
                        semanticColors.warningContainer
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (ffmpegStatus.available) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (ffmpegStatus.available) semanticColors.success else semanticColors.warning
                        )
                        Text(
                            text = if (ffmpegStatus.available) {
                                stringResource(
                                    R.string.opt_ffmpeg_ready,
                                    ffmpegStatus.version ?: "OK"
                                )
                            } else {
                                stringResource(R.string.opt_ffmpeg_missing)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ffmpegStatus.available) semanticColors.success else semanticColors.onWarningContainer
                        )
                    }
                }
            }

            // Honest HTTP Resume note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.opt_resume_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
                Spacer(modifier = Modifier.weight(1f))
                val startGradient = Brush.horizontalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.secondary,
                        MaterialTheme.colorScheme.tertiary
                    )
                )
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .alpha(if (canProceed) 1f else 0.45f)
                        .background(startGradient)
                        .clickable(enabled = canProceed) {
                            onStartDownload(
                                DownloadRequestSpec(
                                    sourceUrl = sourceUrl,
                                    videoInfo = videoInfo,
                                    formatMode = mode,
                                    primaryFormat = primaryFormat,
                                    pairedAudioFormat = effectivePairedAudio,
                                    targetContainer = selectedContainer,
                                    destination = selectedDestination
                                )
                            )
                        }
                        .padding(horizontal = 20.dp)
                        .testTag("start_download_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_start_download),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}
