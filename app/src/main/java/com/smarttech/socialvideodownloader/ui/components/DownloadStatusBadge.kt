package com.smarttech.socialvideodownloader.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.ui.theme.LocalSemanticColors

@Composable
fun DownloadStatusBadge(status: DownloadStatus) {
    val semantic = LocalSemanticColors.current
    val (bg, fg, labelRes) = when (status) {
        DownloadStatus.QUEUED -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            R.string.status_queued
        )
        DownloadStatus.PREPARING -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            R.string.status_preparing
        )
        DownloadStatus.DOWNLOADING -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            R.string.status_downloading
        )
        DownloadStatus.MERGING -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.secondary,
            R.string.status_merging
        )
        DownloadStatus.COMPLETED -> Triple(
            semantic.successContainer,
            semantic.success,
            R.string.status_completed
        )
        DownloadStatus.PAUSED -> Triple(
            semantic.warningContainer,
            semantic.warning,
            R.string.status_paused
        )
        DownloadStatus.FAILED -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error,
            R.string.status_failed
        )
        DownloadStatus.CANCELLED -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            R.string.status_cancelled
        )
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun downloadErrorMessage(code: DownloadErrorCode?): String {
    return when (code) {
        DownloadErrorCode.INVALID_URL -> stringResource(R.string.error_invalid_url)
        DownloadErrorCode.UNSUPPORTED_URL -> stringResource(R.string.error_unsupported_url)
        DownloadErrorCode.NETWORK_INTERRUPTED -> stringResource(R.string.dl_error_network)
        DownloadErrorCode.SERVER_UNAVAILABLE -> stringResource(R.string.dl_error_server)
        DownloadErrorCode.HTTP_ERROR -> stringResource(R.string.dl_error_http)
        DownloadErrorCode.RATE_LIMITED -> stringResource(R.string.dl_error_rate_limited)
        DownloadErrorCode.EXPIRED_OR_FORBIDDEN_URL -> stringResource(R.string.dl_error_expired)
        DownloadErrorCode.VIDEO_UNAVAILABLE -> stringResource(R.string.error_private_unavailable)
        DownloadErrorCode.UNSUPPORTED_FORMAT -> stringResource(R.string.error_unsupported_format)
        DownloadErrorCode.FFMPEG_UNAVAILABLE -> stringResource(R.string.dl_error_ffmpeg_unavailable)
        DownloadErrorCode.FFMPEG_FAILED -> stringResource(R.string.dl_error_ffmpeg_failed)
        DownloadErrorCode.INSUFFICIENT_STORAGE -> stringResource(R.string.dl_error_storage_full)
        DownloadErrorCode.STORAGE_WRITE_FAILED -> stringResource(R.string.dl_error_storage_write)
        DownloadErrorCode.JS_RUNTIME_UNAVAILABLE -> stringResource(R.string.error_js_runtime)
        DownloadErrorCode.PROCESS_INTERRUPTED -> stringResource(R.string.dl_error_interrupted)
        DownloadErrorCode.CANCELLED -> stringResource(R.string.error_cancelled)
        DownloadErrorCode.RESTRICTED_ADULT_CONTENT -> stringResource(R.string.dl_error_restricted_adult_content)
        else -> stringResource(R.string.dl_error_generic)
    }
}
