package com.smarttech.socialvideodownloader.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.FFmpegStatus
import com.smarttech.socialvideodownloader.domain.model.FormatCategory
import com.smarttech.socialvideodownloader.domain.model.FormatSelection
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.downloader.engine.DownloadFormatPlanner
import com.smarttech.socialvideodownloader.ui.state.ExtractionScreenState
import com.smarttech.socialvideodownloader.ui.state.ExtractionUiState
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.ui.theme.LocalSemanticColors
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import com.smarttech.socialvideodownloader.utils.UrlValidator
import java.util.Locale

/**
 * Translucent popup bottom sheet displayed directly over TikTok, YouTube, Instagram, or other
 * apps when the user shares a video link. Immediately shows preview extraction progress, then
 * renders the video thumbnail preview + quality selector + pinned bottom Download button.
 */
@Composable
fun ShareDownloadBottomSheet(
    uiState: ExtractionUiState,
    ffmpegStatus: FFmpegStatus,
    invalidSharedLink: Boolean,
    onSelectCategory: (FormatCategory) -> Unit,
    onSelectFormat: (VideoFormat) -> Unit,
    onRetry: () -> Unit,
    onCancelExtraction: () -> Unit,
    onStartDownload: (DownloadRequestSpec) -> Unit,
    onOpenFullApp: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Sibling backdrop consumes outside taps without merging sheet semantics for TalkBack/tests
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(180)) +
                slideInVertically(
                    animationSpec = tween(260),
                    initialOffsetY = { it / 2 }
                ),
            modifier = Modifier.statusBarsPadding()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .testTag("share_popup_sheet"),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 10.dp, bottom = 16.dp)
                ) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )

                    // Compact Popup Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GradientAppBadge(
                            size = 36.dp,
                            cornerRadius = 11.dp,
                            iconSize = 20.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.share_popup_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sanitizedHost = remember(uiState.urlInput) {
                                UrlValidator.sanitizeForLog(uiState.urlInput)
                                    .takeIf { it.startsWith("http") }
                            }
                            if (sanitizedHost != null) {
                                Text(
                                    text = sanitizedHost,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenFullApp,
                            modifier = Modifier.testTag("share_popup_open_app_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = stringResource(R.string.share_popup_open_app),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("share_popup_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    when {
                        invalidSharedLink -> {
                            SharePopupInvalidState(onClose = onDismiss)
                        }
                        uiState.screenState is ExtractionScreenState.Idle ||
                            uiState.screenState is ExtractionScreenState.Loading -> {
                            SharePopupLoadingState(
                                onCancel = {
                                    onCancelExtraction()
                                    onDismiss()
                                }
                            )
                        }
                        uiState.screenState is ExtractionScreenState.Error -> {
                            SharePopupErrorState(
                                errorCode = uiState.screenState.code,
                                retryable = uiState.screenState.retryable,
                                onRetry = onRetry,
                                onClose = onDismiss
                            )
                        }
                        uiState.screenState is ExtractionScreenState.Success -> {
                            SharePopupSuccessContent(
                                sourceUrl = uiState.urlInput.trim(),
                                videoInfo = uiState.screenState.videoInfo,
                                activeCategory = uiState.activeCategory,
                                selectedVideoFormat = uiState.selectedVideoFormat,
                                selectedAudioFormat = uiState.selectedAudioFormat,
                                currentSelection = uiState.currentSelection,
                                ffmpegStatus = ffmpegStatus,
                                onSelectCategory = onSelectCategory,
                                onSelectFormat = onSelectFormat,
                                onStartDownload = onStartDownload
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharePopupLoadingState(
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .testTag("share_popup_loading"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainer,
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 20.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = stringResource(R.string.share_popup_preparing),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(5.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }

        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text(text = stringResource(R.string.action_cancel))
        }
    }
}

@Composable
private fun SharePopupInvalidState(
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .testTag("share_popup_error"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(36.dp)
        )
        Text(
            text = stringResource(R.string.msg_shared_invalid_url),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Button(
            onClick = onClose,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text(text = stringResource(R.string.action_close))
        }
    }
}

@Composable
private fun SharePopupErrorState(
    errorCode: ExtractionErrorCode,
    retryable: Boolean,
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    val message = when (errorCode) {
        ExtractionErrorCode.INVALID_URL -> stringResource(R.string.error_invalid_url)
        ExtractionErrorCode.UNSUPPORTED_URL -> stringResource(R.string.error_unsupported_url)
        ExtractionErrorCode.NETWORK_UNAVAILABLE -> stringResource(R.string.error_network_unavailable)
        ExtractionErrorCode.EXTRACTION_TIMEOUT -> stringResource(R.string.error_timeout)
        ExtractionErrorCode.CANCELLED -> stringResource(R.string.error_cancelled)
        ExtractionErrorCode.VIDEO_PRIVATE_OR_UNAVAILABLE -> stringResource(R.string.error_private_unavailable)
        ExtractionErrorCode.UNSUPPORTED_FORMAT -> stringResource(R.string.error_unsupported_format)
        ExtractionErrorCode.PYTHON_INIT_FAILURE -> stringResource(R.string.error_python_init)
        ExtractionErrorCode.YTDLP_INIT_ERROR -> stringResource(R.string.error_ytdlp_init)
        ExtractionErrorCode.MISSING_METADATA -> stringResource(R.string.error_missing_metadata)
        ExtractionErrorCode.JS_RUNTIME_UNAVAILABLE -> stringResource(R.string.error_js_runtime)
        ExtractionErrorCode.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
        ExtractionErrorCode.JSON_PARSE_ERROR -> stringResource(R.string.error_json_parse)
        ExtractionErrorCode.RESTRICTED_ADULT_CONTENT -> stringResource(R.string.error_restricted_adult_content)
        ExtractionErrorCode.EXTRACTION_FAILED -> stringResource(R.string.error_generic)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("share_popup_error"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.errorContainer
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onClose,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(text = stringResource(R.string.action_close))
            }
            if (retryable) {
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_retry))
                }
            }
        }
    }
}

@Composable
private fun SharePopupSuccessContent(
    sourceUrl: String,
    videoInfo: VideoInfo,
    activeCategory: FormatCategory,
    selectedVideoFormat: VideoFormat?,
    selectedAudioFormat: VideoFormat?,
    currentSelection: FormatSelection?,
    ffmpegStatus: FFmpegStatus,
    onSelectCategory: (FormatCategory) -> Unit,
    onSelectFormat: (VideoFormat) -> Unit,
    onStartDownload: (DownloadRequestSpec) -> Unit
) {
    val semantic = LocalSemanticColors.current
    val progressive = videoInfo.videoWithAudioFormats
    val videoOnly = videoInfo.videoOnlyFormats
    val audioOnly = videoInfo.audioOnlyFormats

    // Resolve effective category if current tab happens to be empty
    val effectiveCategory = remember(activeCategory, progressive, videoOnly, audioOnly) {
        when (activeCategory) {
            FormatCategory.VIDEO_AND_AUDIO -> if (progressive.isNotEmpty()) activeCategory else null
            FormatCategory.VIDEO_ONLY -> if (videoOnly.isNotEmpty()) activeCategory else null
            FormatCategory.AUDIO_ONLY -> if (audioOnly.isNotEmpty()) activeCategory else null
            FormatCategory.UNKNOWN -> null
        } ?: when {
            progressive.isNotEmpty() -> FormatCategory.VIDEO_AND_AUDIO
            videoOnly.isNotEmpty() -> FormatCategory.VIDEO_ONLY
            else -> FormatCategory.AUDIO_ONLY
        }
    }

    val formatsForTab = when (effectiveCategory) {
        FormatCategory.VIDEO_AND_AUDIO -> progressive
        FormatCategory.VIDEO_ONLY -> videoOnly
        FormatCategory.AUDIO_ONLY -> audioOnly
        FormatCategory.UNKNOWN -> emptyList()
    }

    val selection = currentSelection ?: when {
        progressive.isNotEmpty() -> FormatSelection.ProgressiveVideo(progressive.first())
        videoOnly.isNotEmpty() -> FormatSelection.VideoWithAudioPair(videoOnly.first(), audioOnly.firstOrNull())
        audioOnly.isNotEmpty() -> FormatSelection.AudioOnly(audioOnly.first())
        else -> null
    }

    if (selection == null) {
        SharePopupErrorState(
            errorCode = ExtractionErrorCode.UNSUPPORTED_FORMAT,
            retryable = false,
            onRetry = {},
            onClose = {}
        )
        return
    }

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

    val containerOptions = remember(mode, primaryFormat.ext, ffmpegStatus.available) {
        when (mode) {
            DownloadFormatMode.AUDIO_ONLY -> {
                if (ffmpegStatus.available) listOf("m4a", "mp3")
                else listOf(primaryFormat.ext.lowercase(Locale.US))
            }
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> listOf("mp4", "webm")
            DownloadFormatMode.PROGRESSIVE -> listOf(primaryFormat.ext.lowercase(Locale.US))
        }.distinct()
    }

    var selectedContainer by remember(mode, primaryFormat.formatId, containerOptions) {
        val default = when (mode) {
            DownloadFormatMode.AUDIO_ONLY -> if ("m4a" in containerOptions) "m4a" else containerOptions.first()
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> if (primaryFormat.ext.equals("webm", true)) "webm" else "mp4"
            DownloadFormatMode.PROGRESSIVE -> containerOptions.first()
        }
        mutableStateOf(default)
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
    val canDownload = !needsFfmpegForMerge || (ffmpegStatus.available && effectivePairedAudio != null)

    val estimatedBytes = remember(primaryFormat, effectivePairedAudio, mode) {
        when (mode) {
            DownloadFormatMode.VIDEO_AUDIO_PAIR -> {
                val v = primaryFormat.filesizeBytes
                val a = effectivePairedAudio?.filesizeBytes
                if (v != null && a != null) v + a else v ?: a
            }
            else -> primaryFormat.filesizeBytes
        }
    }
    val estimatedLabel = MetadataFormatters.formatFileSize(estimatedBytes)
    val durationLabel = MetadataFormatters.formatDuration(videoInfo.durationSeconds)

    Column(modifier = Modifier.fillMaxWidth()) {
        // Scrollable video preview + options area (shrinks on short/landscape screens)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Video preview card with large thumbnail & overlaid badges
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("share_popup_preview_card"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (!videoInfo.thumbnailUrl.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(videoInfo.thumbnailUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = stringResource(R.string.cd_video_thumbnail),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primaryContainer,
                                                MaterialTheme.colorScheme.secondaryContainer,
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Movie,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }

                        // Translucent center play badge
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.48f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        // Bottom gradient scrim with platform & duration pills
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                    )
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    MaterialTheme.colorScheme.primary,
                                                    MaterialTheme.colorScheme.tertiary
                                                )
                                            )
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Public,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = videoInfo.extractor,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (durationLabel != null) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.78f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Schedule,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = durationLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFamily
                                                ),
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = videoInfo.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!videoInfo.uploader.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = videoInfo.uploader,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(semantic.success)
                                )
                                Text(
                                    text = stringResource(R.string.badge_ready_to_download),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = semantic.success,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Category pills (only show available categories)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.share_popup_quality_label),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                val categories = buildList {
                    if (progressive.isNotEmpty()) {
                        add(Triple(FormatCategory.VIDEO_AND_AUDIO, R.string.share_popup_tab_video, Icons.Rounded.VideoLibrary))
                    }
                    if (videoOnly.isNotEmpty()) {
                        add(Triple(FormatCategory.VIDEO_ONLY, R.string.share_popup_tab_hd_merge, Icons.Rounded.Videocam))
                    }
                    if (audioOnly.isNotEmpty()) {
                        add(Triple(FormatCategory.AUDIO_ONLY, R.string.share_popup_tab_audio, Icons.Rounded.Audiotrack))
                    }
                }

                if (categories.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { (cat, labelRes, icon) ->
                            FilterChip(
                                selected = effectiveCategory == cat,
                                onClick = {
                                    if (effectiveCategory != cat) {
                                        onSelectCategory(cat)
                                        val firstInCat = when (cat) {
                                            FormatCategory.VIDEO_AND_AUDIO -> progressive.firstOrNull()
                                            FormatCategory.VIDEO_ONLY -> videoOnly.firstOrNull()
                                            FormatCategory.AUDIO_ONLY -> audioOnly.firstOrNull()
                                            FormatCategory.UNKNOWN -> null
                                        }
                                        if (firstInCat != null) {
                                            onSelectFormat(firstInCat)
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(stringResource(labelRes), maxLines = 1) },
                                shape = RoundedCornerShape(12.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }

                // Compact selectable format/quality chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    formatsForTab.take(12).forEach { fmt ->
                        val isSelected = selectedVideoFormat?.formatId == fmt.formatId ||
                            selectedAudioFormat?.formatId == fmt.formatId ||
                            (selectedVideoFormat == null && selectedAudioFormat == null && fmt.formatId == primaryFormat.formatId)
                        val label = if (fmt.category == FormatCategory.AUDIO_ONLY) {
                            val br = MetadataFormatters.formatBitrate(fmt.abrKbps ?: fmt.tbrKbps)
                                ?: fmt.ext.uppercase(Locale.US)
                            "$br · ${fmt.ext.uppercase(Locale.US)}"
                        } else {
                            val res = MetadataFormatters.formatShortResolution(fmt) ?: fmt.formatId
                            val sz = MetadataFormatters.formatFileSize(fmt.filesizeBytes)
                            if (sz != null) "$res · $sz" else "$res · ${fmt.ext.uppercase(Locale.US)}"
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = { if (!isSelected) onSelectFormat(fmt) },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            } else null,
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFamily
                                    ),
                                    maxLines = 1
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.secondary
                            )
                        )
                    }
                }
            }

            // Container options (MP4 / WebM / M4A / MP3)
            if (containerOptions.size > 1) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.opt_container_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    containerOptions.forEach { ext ->
                        FilterChip(
                            selected = selectedContainer == ext,
                            onClick = { selectedContainer = ext },
                            label = {
                                Text(
                                    text = ext.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            }

            // FFmpeg status warning if HD merge requires FFmpeg and it is unavailable
            if (needsFfmpegForMerge && (!ffmpegStatus.available || effectivePairedAudio == null)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.warningContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (!ffmpegStatus.available) Icons.Rounded.WarningAmber else Icons.Rounded.MergeType,
                            contentDescription = null,
                            tint = semantic.warning,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (!ffmpegStatus.available) {
                                stringResource(R.string.opt_ffmpeg_missing)
                            } else {
                                stringResource(R.string.opt_auto_audio_none)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.onWarningContainer
                        )
                    }
                }
            }
        }

        // Pinned glowing gradient Download button at the bottom of the popup
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            val downloadGradient = Brush.horizontalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.secondary,
                    MaterialTheme.colorScheme.tertiary
                )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .alpha(if (canDownload) 1f else 0.45f)
                    .background(downloadGradient)
                    .clickable(enabled = canDownload) {
                        onStartDownload(
                            DownloadRequestSpec(
                                sourceUrl = sourceUrl,
                                videoInfo = videoInfo,
                                formatMode = mode,
                                primaryFormat = primaryFormat,
                                pairedAudioFormat = effectivePairedAudio,
                                targetContainer = selectedContainer,
                                destination = DownloadFormatPlanner.defaultDestinationFor(mode)
                            )
                        )
                    }
                    .padding(horizontal = 18.dp)
                    .testTag("share_popup_download_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.share_popup_download_now),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    if (estimatedLabel != null) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.22f)
                        ) {
                            Text(
                                text = estimatedLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
