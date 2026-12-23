package com.smarttech.socialvideodownloader.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.data.preferences.AppLanguage
import com.smarttech.socialvideodownloader.data.preferences.AppThemeMode
import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.FFmpegStatus
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineDiagnosticsSheet(
    status: EngineStatus?,
    ffmpegStatus: FFmpegStatus = FFmpegStatus(),
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .testTag("engine_diagnostics_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.sheet_engine_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (status == null) {
                Text(
                    text = stringResource(R.string.diag_not_initialized),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DiagRow(
                            label = stringResource(R.string.diag_python_version),
                            value = status.pythonVersion ?: stringResource(R.string.diag_unavailable),
                            ok = status.pythonVersion != null
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DiagRow(
                            label = stringResource(R.string.diag_ytdlp_status),
                            value = status.ytDlpVersion
                                ?: status.ytDlpInitError
                                ?: stringResource(R.string.diag_unavailable),
                            ok = status.ytDlpAvailable
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DiagRow(
                            label = stringResource(R.string.diag_ejs_status),
                            value = if (status.ejsAvailable) {
                                stringResource(R.string.diag_available)
                            } else {
                                stringResource(R.string.diag_unavailable)
                            },
                            ok = status.ejsAvailable
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DiagRow(
                            label = stringResource(R.string.diag_certifi_status),
                            value = if (status.certifiAvailable) {
                                stringResource(R.string.diag_available)
                            } else {
                                stringResource(R.string.diag_unavailable)
                            },
                            ok = status.certifiAvailable
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DiagRow(
                            label = stringResource(R.string.diag_js_runtime_status),
                            value = status.jsRuntimeName ?: stringResource(R.string.diag_unavailable),
                            ok = status.jsRuntimeAvailable
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DiagRow(
                            label = stringResource(R.string.diag_ffmpeg_status),
                            value = if (ffmpegStatus.available) {
                                ffmpegStatus.version ?: stringResource(R.string.diag_available)
                            } else {
                                ffmpegStatus.errorDetail ?: stringResource(R.string.diag_unavailable)
                            },
                            ok = ffmpegStatus.available
                        )
                        if (ffmpegStatus.primaryAbi.isNotBlank()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DiagRow(
                                label = stringResource(R.string.diag_cpu_abi),
                                value = ffmpegStatus.primaryAbi,
                                ok = ffmpegStatus.primaryAbi == "arm64-v8a" || ffmpegStatus.primaryAbi == "x86_64"
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.diag_ffmpeg_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_close))
                }
            }
        }
    }
}

@Composable
private fun DiagRow(
    label: String,
    value: String,
    ok: Boolean
) {
    val semanticColors = LocalSemanticColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFamily
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (ok) semanticColors.success else semanticColors.warning,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun SettingsDialog(
    currentLanguage: AppLanguage,
    currentThemeMode: AppThemeMode,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                SettingsRadioOption(
                    selected = currentLanguage == AppLanguage.SYSTEM,
                    label = stringResource(R.string.lang_system),
                    onClick = { onSelectLanguage(AppLanguage.SYSTEM) },
                    testTag = "lang_system_option"
                )
                SettingsRadioOption(
                    selected = currentLanguage == AppLanguage.ENGLISH,
                    label = stringResource(R.string.lang_english),
                    onClick = { onSelectLanguage(AppLanguage.ENGLISH) },
                    testTag = "lang_english_option"
                )
                SettingsRadioOption(
                    selected = currentLanguage == AppLanguage.ARABIC,
                    label = stringResource(R.string.lang_arabic),
                    onClick = { onSelectLanguage(AppLanguage.ARABIC) },
                    testTag = "lang_arabic_option"
                )

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.settings_theme),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                SettingsRadioOption(
                    selected = currentThemeMode == AppThemeMode.SYSTEM,
                    label = stringResource(R.string.theme_system),
                    onClick = { onSelectThemeMode(AppThemeMode.SYSTEM) },
                    testTag = "theme_system_option"
                )
                SettingsRadioOption(
                    selected = currentThemeMode == AppThemeMode.LIGHT,
                    label = stringResource(R.string.theme_light),
                    onClick = { onSelectThemeMode(AppThemeMode.LIGHT) },
                    testTag = "theme_light_option"
                )
                SettingsRadioOption(
                    selected = currentThemeMode == AppThemeMode.DARK,
                    label = stringResource(R.string.theme_dark),
                    onClick = { onSelectThemeMode(AppThemeMode.DARK) },
                    testTag = "theme_dark_option"
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun SettingsRadioOption(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RadioButton(
            selected = selected,
            onClick = null
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
