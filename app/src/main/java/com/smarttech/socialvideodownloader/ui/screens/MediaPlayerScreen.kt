package com.smarttech.socialvideodownloader.ui.screens

import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.MediaType
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.utils.MediaSearchMatcher
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun MediaPlayerScreen(
    item: LibraryMediaItem,
    onClose: () -> Unit,
    onOpenExternally: (LibraryMediaItem) -> Unit
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isFullscreen by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf((item.duration ?: 0L) * 1000L) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPreviewMs by remember { mutableLongStateOf(0L) }

    val uriString = item.filePathOrUri
    val isSupportedFormat = remember(item.fileExtension) {
        MediaSearchMatcher.isPlaybackSupportedExtension(item.fileExtension)
    }
    var playbackErrorRes by remember(item.id, uriString) {
        mutableStateOf(
            when {
                item.isMissing || uriString.isNullOrBlank() -> R.string.player_error_missing
                !isSupportedFormat -> R.string.player_error_unsupported
                else -> null
            }
        )
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onClose()
        }
    }

    // Apply fullscreen landscape & immersive system bars for video
    DisposableEffect(isFullscreen, activity) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    val exoPlayer = remember(item.id, uriString, playbackErrorRes == null) {
        if (playbackErrorRes != null || uriString.isNullOrBlank()) {
            null
        } else {
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(
                    if (item.mediaType == MediaType.AUDIO) {
                        C.AUDIO_CONTENT_TYPE_MUSIC
                    } else {
                        C.AUDIO_CONTENT_TYPE_MOVIE
                    }
                )
                .build()

            ExoPlayer.Builder(context)
                .setAudioAttributes(audioAttrs, true)
                .setHandleAudioBecomingNoisy(true)
                .build()
                .apply {
                    setMediaItem(MediaItem.fromUri(Uri.parse(uriString)))
                    prepare()
                    playWhenReady = true
                }
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        if (exoPlayer == null) return@DisposableEffect onDispose {}

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackErrorRes = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> R.string.player_error_missing
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> R.string.player_error_unsupported
                    else -> R.string.player_error_generic
                }
            }
        }
        exoPlayer.addListener(listener)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying, isSeeking) {
        while (exoPlayer != null && playbackErrorRes == null) {
            if (!isSeeking) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
            }
            delay(350L)
        }
    }

    val scrimBg = Color.Black
    val onOverlay = Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (item.mediaType == MediaType.AUDIO) MaterialTheme.colorScheme.background else scrimBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (item.mediaType == MediaType.VIDEO) {
                    showControls = !showControls
                }
            }
            .testTag("media_player_screen")
    ) {
        val errorRes = playbackErrorRes
        if (errorRes != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.player_error_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (item.mediaType == MediaType.AUDIO) MaterialTheme.colorScheme.onBackground else onOverlay,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.size(8.dp))
                val msg = if (errorRes == R.string.player_error_unsupported) {
                    stringResource(errorRes, item.fileExtension.uppercase())
                } else {
                    stringResource(errorRes)
                }
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (item.mediaType == MediaType.AUDIO) MaterialTheme.colorScheme.onSurfaceVariant else onOverlay.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.size(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onClose) {
                        Text(stringResource(R.string.action_close))
                    }
                    if (!item.isMissing && !item.filePathOrUri.isNullOrBlank()) {
                        Button(
                            onClick = { onOpenExternally(item) },
                            modifier = Modifier.testTag("player_open_external_button")
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_open_external))
                        }
                    }
                }
            }
        } else {
            // Video surface or Audio visual
            if (item.mediaType == MediaType.VIDEO && exoPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            player = exoPlayer
                        }
                    },
                    update = { view ->
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Local Audio Player visual card
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 32.dp, vertical = 96.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(32.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(196.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = stringResource(R.string.cd_audio_artwork),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(88.dp)
                            )
                        }
                    }
                    Spacer(Modifier.size(28.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "${item.platformName} · ${item.fileExtension.uppercase()}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (isBuffering && item.mediaType == MediaType.VIDEO) {
                CircularProgressIndicator(
                    color = onOverlay,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            val controlsVisible = item.mediaType == MediaType.AUDIO || showControls
            if (controlsVisible) {
                val fgColor = if (item.mediaType == MediaType.AUDIO) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    onOverlay
                }

                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .then(
                            if (item.mediaType == MediaType.VIDEO) {
                                Modifier.background(
                                    Brush.verticalGradient(
                                        listOf(scrimBg.copy(alpha = 0.72f), Color.Transparent)
                                    )
                                )
                            } else {
                                Modifier
                            }
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("player_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = fgColor
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = fgColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onOpenExternally(item) }) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = stringResource(R.string.action_open_external),
                            tint = fgColor
                        )
                    }
                }

                // Bottom playback controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .then(
                            if (item.mediaType == MediaType.VIDEO) {
                                Modifier.background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, scrimBg.copy(alpha = 0.8f))
                                    )
                                )
                            } else {
                                Modifier
                            }
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    val displayPos = if (isSeeking) seekPreviewMs else positionMs

                    Slider(
                        value = displayPos.coerceIn(0L, safeDuration).toFloat(),
                        onValueChange = { value ->
                            isSeeking = true
                            seekPreviewMs = value.toLong()
                        },
                        onValueChangeFinished = {
                            exoPlayer?.seekTo(seekPreviewMs)
                            positionMs = seekPreviewMs
                            isSeeking = false
                        },
                        valueRange = 0f..safeDuration.toFloat(),
                        colors = if (item.mediaType == MediaType.VIDEO) {
                            SliderDefaults.colors(
                                thumbColor = onOverlay,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = onOverlay.copy(alpha = 0.35f)
                            )
                        } else {
                            SliderDefaults.colors()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = MetadataFormatters.formatDuration(displayPos / 1000L) ?: "00:00",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = fgColor.copy(alpha = 0.9f)
                        )
                        Text(
                            text = MetadataFormatters.formatDuration(durationMs / 1000L) ?: "00:00",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = fgColor.copy(alpha = 0.9f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                exoPlayer?.let { p ->
                                    p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L))
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = stringResource(R.string.player_cd_rewind),
                                tint = fgColor,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Spacer(Modifier.width(12.dp))

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(60.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    exoPlayer?.let { p ->
                                        if (p.isPlaying) {
                                            p.pause()
                                        } else {
                                            if (p.playbackState == Player.STATE_ENDED) {
                                                p.seekTo(0L)
                                            }
                                            p.play()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("player_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(
                                        if (isPlaying) R.string.player_cd_pause else R.string.player_cd_play
                                    ),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(12.dp))

                        IconButton(
                            onClick = {
                                exoPlayer?.let { p ->
                                    val target = p.currentPosition + 10_000L
                                    p.seekTo(
                                        if (p.duration > 0L) target.coerceAtMost(p.duration) else target
                                    )
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = stringResource(R.string.player_cd_forward),
                                tint = fgColor,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        if (item.mediaType == MediaType.VIDEO) {
                            Spacer(Modifier.width(12.dp))
                            IconButton(
                                onClick = { isFullscreen = !isFullscreen },
                                modifier = Modifier.testTag("player_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) {
                                        Icons.Rounded.FullscreenExit
                                    } else {
                                        Icons.Rounded.Fullscreen
                                    },
                                    contentDescription = stringResource(
                                        if (isFullscreen) {
                                            R.string.player_cd_fullscreen_exit
                                        } else {
                                            R.string.player_cd_fullscreen_enter
                                        }
                                    ),
                                    tint = fgColor,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
