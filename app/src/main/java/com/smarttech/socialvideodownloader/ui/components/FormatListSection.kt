package com.smarttech.socialvideodownloader.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.FormatCategory
import com.smarttech.socialvideodownloader.domain.model.FormatSelection
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.ui.theme.LocalSemanticColors
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import java.util.Locale

@Composable
fun FormatListSection(
    videoInfo: VideoInfo,
    activeCategory: FormatCategory,
    selectedVideoFormat: VideoFormat?,
    selectedAudioFormat: VideoFormat?,
    currentSelection: FormatSelection?,
    onSelectCategory: (FormatCategory) -> Unit,
    onSelectFormat: (VideoFormat) -> Unit,
    onClearSelection: () -> Unit,
    onOpenDownloadOptions: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val progressiveFormats = videoInfo.videoWithAudioFormats
    val videoOnlyFormats = videoInfo.videoOnlyFormats
    val audioOnlyFormats = videoInfo.audioOnlyFormats

    val displayedFormats = when (activeCategory) {
        FormatCategory.VIDEO_AND_AUDIO -> progressiveFormats
        FormatCategory.VIDEO_ONLY -> videoOnlyFormats
        FormatCategory.AUDIO_ONLY -> audioOnlyFormats
        FormatCategory.UNKNOWN -> emptyList()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Separated Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryChip(
                selected = activeCategory == FormatCategory.VIDEO_AND_AUDIO,
                label = stringResource(R.string.tab_video_audio, progressiveFormats.size),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                onClick = { onSelectCategory(FormatCategory.VIDEO_AND_AUDIO) },
                testTag = "tab_video_audio"
            )
            CategoryChip(
                selected = activeCategory == FormatCategory.VIDEO_ONLY,
                label = stringResource(R.string.tab_video_only, videoOnlyFormats.size),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                onClick = { onSelectCategory(FormatCategory.VIDEO_ONLY) },
                testTag = "tab_video_only"
            )
            CategoryChip(
                selected = activeCategory == FormatCategory.AUDIO_ONLY,
                label = stringResource(R.string.tab_audio_only, audioOnlyFormats.size),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Audiotrack,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                onClick = { onSelectCategory(FormatCategory.AUDIO_ONLY) },
                testTag = "tab_audio_only"
            )
        }

        // Phase 2 FFmpeg-Ready Selection Summary Banner
        AnimatedVisibility(
            visible = currentSelection != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            if (currentSelection != null) {
                SelectionPlanCard(
                    selection = currentSelection,
                    onClearSelection = onClearSelection,
                    onOpenDownloadOptions = onOpenDownloadOptions
                )
            }
        }

        if (displayedFormats.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.empty_category_formats),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                displayedFormats.forEach { format ->
                    val isSelected = selectedVideoFormat?.formatId == format.formatId ||
                        selectedAudioFormat?.formatId == format.formatId
                    FormatItemCard(
                        format = format,
                        isSelected = isSelected,
                        onClick = { onSelectFormat(format) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(
    selected: Boolean,
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        },
        leadingIcon = icon,
        shape = RoundedCornerShape(14.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
private fun SelectionPlanCard(
    selection: FormatSelection,
    onClearSelection: () -> Unit,
    onOpenDownloadOptions: () -> Unit
) {
    val descriptionText = when (selection) {
        is FormatSelection.ProgressiveVideo -> {
            val res = MetadataFormatters.formatShortResolution(selection.video) ?: selection.video.formatId
            stringResource(
                R.string.selection_progressive,
                "$res · ${selection.video.ext.uppercase(Locale.US)}"
            )
        }
        is FormatSelection.VideoWithAudioPair -> {
            val vRes = MetadataFormatters.formatShortResolution(selection.video) ?: selection.video.formatId
            val vDesc = "$vRes ${selection.video.ext.uppercase(Locale.US)}"
            if (selection.audio != null) {
                val aRate = MetadataFormatters.formatBitrate(selection.audio.abrKbps ?: selection.audio.tbrKbps)
                    ?: selection.audio.formatId
                val aDesc = "$aRate ${selection.audio.ext.uppercase(Locale.US)}"
                stringResource(R.string.selection_video_with_audio_pair, vDesc, aDesc)
            } else {
                stringResource(R.string.selection_video_only_no_audio, vDesc)
            }
        }
        is FormatSelection.AudioOnly -> {
            val aRate = MetadataFormatters.formatBitrate(selection.audio.abrKbps ?: selection.audio.tbrKbps)
                ?: selection.audio.formatId
            stringResource(
                R.string.selection_audio_only,
                "$aRate · ${selection.audio.ext.uppercase(Locale.US)}"
            )
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("selection_plan_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = if (selection is FormatSelection.VideoWithAudioPair) {
                        Icons.Rounded.MergeType
                    } else {
                        Icons.Rounded.CheckCircle
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.selection_summary_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = descriptionText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = stringResource(R.string.selection_phase1_notice),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                    )
                }
                IconButton(
                    onClick = onClearSelection,
                    modifier = Modifier.testTag("clear_selection_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_clear_selection),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            val ctaGradient = Brush.horizontalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.secondary,
                    MaterialTheme.colorScheme.tertiary
                )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ctaGradient)
                    .clickable(onClick = onOpenDownloadOptions)
                    .testTag("open_download_options_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_download_options),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatItemCard(
    format: VideoFormat,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val semanticColors = LocalSemanticColors.current

    val primaryTitle = when (format.category) {
        FormatCategory.AUDIO_ONLY -> {
            MetadataFormatters.formatBitrate(format.abrKbps ?: format.tbrKbps)
                ?: format.formatNote
                ?: stringResource(R.string.badge_audio_only_stream)
        }
        else -> {
            MetadataFormatters.formatResolution(format)
                ?: stringResource(R.string.label_resolution_unavailable)
        }
    }

    val rawSize = MetadataFormatters.formatFileSize(format.filesizeBytes)
    val displaySize = when {
        rawSize != null && format.isApproxFilesize -> stringResource(R.string.label_approx_size, rawSize)
        rawSize != null -> rawSize
        else -> stringResource(R.string.label_size_unavailable)
    }

    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("format_item_${format.formatId}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 2.dp else 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isSelected) {
                    Icons.Rounded.CheckCircle
                } else {
                    Icons.Rounded.RadioButtonUnchecked
                },
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                },
                modifier = Modifier.size(22.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = primaryTitle,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = displaySize,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = if (rawSize != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                // Badges row: stream status, container, codecs, fps, ID
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when (format.category) {
                        FormatCategory.VIDEO_AND_AUDIO -> {
                            FormatBadge(
                                text = stringResource(R.string.badge_complete_stream),
                                backgroundColor = semanticColors.successContainer,
                                contentColor = semanticColors.success
                            )
                        }
                        FormatCategory.VIDEO_ONLY -> {
                            FormatBadge(
                                text = stringResource(R.string.badge_video_only_stream),
                                backgroundColor = semanticColors.warningContainer,
                                contentColor = semanticColors.warning,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.VolumeOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                        tint = semanticColors.warning
                                    )
                                }
                            )
                        }
                        FormatCategory.AUDIO_ONLY -> {
                            FormatBadge(
                                text = stringResource(R.string.badge_audio_only_stream),
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        }
                        FormatCategory.UNKNOWN -> Unit
                    }

                    FormatBadge(
                        text = format.ext.uppercase(Locale.US),
                        backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        monospace = true
                    )

                    MetadataFormatters.shortCodecName(format.vcodec)?.let { vCodec ->
                        FormatBadge(
                            text = vCodec,
                            backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            monospace = true
                        )
                    }

                    MetadataFormatters.shortCodecName(format.acodec)?.let { aCodec ->
                        FormatBadge(
                            text = aCodec,
                            backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            monospace = true
                        )
                    }

                    format.fps?.let { fps ->
                        val fpsLabel = if (fps % 1.0 == 0.0) {
                            fps.toInt().toString()
                        } else {
                            String.format(Locale.US, "%.1f", fps)
                        }
                        FormatBadge(
                            text = stringResource(R.string.label_fps, fpsLabel),
                            backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            monospace = true
                        )
                    }

                    if (format.isWatermarked) {
                        FormatBadge(
                            text = stringResource(R.string.badge_watermarked),
                            backgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }

                    FormatBadge(
                        text = stringResource(R.string.label_format_id, format.formatId),
                        backgroundColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        monospace = true
                    )
                }

                // Explicit FFmpeg requirement note on video-only formats
                if (format.requiresAudioMerge) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MergeType,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = semanticColors.warning
                        )
                        Text(
                            text = stringResource(R.string.badge_needs_ffmpeg),
                            style = MaterialTheme.typography.labelSmall,
                            color = semanticColors.warning
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatBadge(
    text: String,
    backgroundColor: Color,
    contentColor: Color,
    monospace: Boolean = false,
    icon: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = backgroundColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            icon?.invoke()
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.let { base ->
                    if (monospace) base.copy(fontFamily = JetBrainsMonoFamily) else base
                },
                color = contentColor,
                maxLines = 1
            )
        }
    }
}
