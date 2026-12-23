package com.smarttech.socialvideodownloader.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.data.preferences.AppLanguage
import com.smarttech.socialvideodownloader.data.preferences.AppThemeMode
import com.smarttech.socialvideodownloader.domain.model.StorageStats
import com.smarttech.socialvideodownloader.ui.components.GradientAppBadge
import com.smarttech.socialvideodownloader.ui.theme.JetBrainsMonoFamily
import com.smarttech.socialvideodownloader.utils.MetadataFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentLanguage: AppLanguage,
    currentThemeMode: AppThemeMode,
    maxConcurrentDownloads: Int,
    storageStats: StorageStats,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSetMaxConcurrent: (Int) -> Unit,
    onOpenStorageManagement: () -> Unit,
    onOpenEngineDiagnostics: () -> Unit,
    onOpenDiagnosticReport: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showDeveloperDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    val currentLanguageLabel = when (currentLanguage) {
        AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
        AppLanguage.ENGLISH -> stringResource(R.string.lang_english)
        AppLanguage.ARABIC -> stringResource(R.string.lang_arabic)
    }

    val currentThemeLabel = when (currentThemeMode) {
        AppThemeMode.SYSTEM -> stringResource(R.string.theme_system)
        AppThemeMode.LIGHT -> stringResource(R.string.theme_light)
        AppThemeMode.DARK -> stringResource(R.string.theme_dark)
    }

    val formattedStorageSize = remember(storageStats.totalStorageBytes) {
        MetadataFormatters.formatFileSize(storageStats.totalStorageBytes) ?: "0 B"
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.settings_screen_title),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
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
                        color = primaryGlow.copy(alpha = 0.07f),
                        radius = size.minDimension * 0.68f,
                        center = Offset(x = size.width * 0.12f, y = size.height * 0.03f)
                    )
                    drawCircle(
                        color = tertiaryGlow.copy(alpha = 0.05f),
                        radius = size.minDimension * 0.48f,
                        center = Offset(x = size.width * 0.95f, y = size.height * 0.38f)
                    )
                }
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Hero summary header card
                item {
                    SettingsHeroCard(
                        appVersion = appVersion,
                        totalFiles = storageStats.totalFiles,
                        usedSpaceLabel = formattedStorageSize,
                        maxConcurrentDownloads = maxConcurrentDownloads,
                        onOpenEngineDiagnostics = onOpenEngineDiagnostics
                    )
                }

                // Section 1: General (Language & Theme)
                item {
                    SettingsSection(title = stringResource(R.string.settings_section_general)) {
                        SettingsRow(
                            icon = Icons.Rounded.Language,
                            iconTint = MaterialTheme.colorScheme.primary,
                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                            title = stringResource(R.string.settings_language),
                            subtitle = stringResource(R.string.settings_language_desc),
                            valuePill = currentLanguageLabel,
                            onClick = { showLanguageDialog = true },
                            modifier = Modifier.testTag("settings_language_row")
                        )
                        SettingsRowDivider()
                        SettingsRow(
                            icon = Icons.Rounded.Palette,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                            title = stringResource(R.string.settings_theme),
                            subtitle = stringResource(R.string.settings_theme_desc),
                            valuePill = currentThemeLabel,
                            onClick = { showThemeDialog = true },
                            modifier = Modifier.testTag("settings_theme_row")
                        )
                    }
                }

                // Section 2: Downloads & Storage
                item {
                    SettingsSection(title = stringResource(R.string.settings_section_downloads)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                SettingsIconBadge(
                                    icon = Icons.Rounded.Speed,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.label_concurrency),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_concurrency_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                ValuePillBadge(
                                    text = stringResource(
                                        R.string.settings_concurrency_value,
                                        maxConcurrentDownloads
                                    ),
                                    monospace = true,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }

                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val limits = listOf(1, 2, 3)
                                limits.forEachIndexed { index, limit ->
                                    val selected = maxConcurrentDownloads == limit
                                    SegmentedButton(
                                        selected = selected,
                                        onClick = { onSetMaxConcurrent(limit) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = limits.size
                                        ),
                                        colors = SegmentedButtonDefaults.colors(
                                            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            activeBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                            inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                        ),
                                        icon = {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = limit.toString(),
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_concurrency_$limit")
                                    )
                                }
                            }
                        }

                        SettingsRowDivider()

                        SettingsRow(
                            icon = Icons.Rounded.Storage,
                            iconTint = MaterialTheme.colorScheme.primary,
                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                            title = stringResource(R.string.settings_storage_row_title),
                            subtitle = stringResource(R.string.settings_storage_row_desc),
                            valuePill = formattedStorageSize,
                            monospacePill = true,
                            onClick = onOpenStorageManagement,
                            modifier = Modifier.testTag("settings_storage_row")
                        )
                    }
                }

                // Section 3: Local Engine & Diagnostics
                item {
                    SettingsSection(title = stringResource(R.string.settings_section_engine)) {
                        SettingsRow(
                            icon = Icons.Rounded.DeveloperBoard,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                            title = stringResource(R.string.action_engine_info),
                            subtitle = stringResource(R.string.app_subtitle_local),
                            onClick = onOpenEngineDiagnostics,
                            modifier = Modifier.testTag("settings_diagnostics_row")
                        )
                        SettingsRowDivider()
                        SettingsRow(
                            icon = Icons.Rounded.BugReport,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                            title = stringResource(R.string.settings_diag_report_title),
                            subtitle = stringResource(R.string.settings_diag_report_desc),
                            onClick = onOpenDiagnosticReport,
                            modifier = Modifier.testTag("settings_diag_report_row")
                        )
                    }
                }

                // Section 4: Share & About (Share App + Developer Info)
                item {
                    SettingsSection(title = stringResource(R.string.settings_section_about)) {
                        SettingsRow(
                            icon = Icons.Rounded.Share,
                            iconTint = MaterialTheme.colorScheme.primary,
                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                            title = stringResource(R.string.settings_share_app_title),
                            subtitle = stringResource(R.string.settings_share_app_desc),
                            onClick = { shareApp(context) },
                            modifier = Modifier.testTag("settings_share_app_row")
                        )
                        SettingsRowDivider()
                        SettingsRow(
                            icon = Icons.Rounded.Person,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                            title = stringResource(R.string.settings_developer_title),
                            subtitle = stringResource(R.string.settings_developer_desc),
                            onClick = { showDeveloperDialog = true },
                            modifier = Modifier.testTag("settings_developer_row")
                        )
                    }
                }

                // Clean privacy footer pill
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.badge_no_backend),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = if (appVersion.isNotBlank()) {
                                "${stringResource(R.string.app_name)} · v$appVersion"
                            } else {
                                stringResource(R.string.app_name)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        SingleChoicePickerDialog(
            title = stringResource(R.string.settings_language),
            options = listOf(
                Triple(AppLanguage.SYSTEM, stringResource(R.string.lang_system), "lang_system_option"),
                Triple(AppLanguage.ENGLISH, stringResource(R.string.lang_english), "lang_english_option"),
                Triple(AppLanguage.ARABIC, stringResource(R.string.lang_arabic), "lang_arabic_option")
            ),
            selected = currentLanguage,
            onSelect = { chosen ->
                onSelectLanguage(chosen)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showThemeDialog) {
        SingleChoicePickerDialog(
            title = stringResource(R.string.settings_theme),
            options = listOf(
                Triple(AppThemeMode.SYSTEM, stringResource(R.string.theme_system), "theme_system_option"),
                Triple(AppThemeMode.LIGHT, stringResource(R.string.theme_light), "theme_light_option"),
                Triple(AppThemeMode.DARK, stringResource(R.string.theme_dark), "theme_dark_option")
            ),
            selected = currentThemeMode,
            onSelect = { chosen ->
                onSelectThemeMode(chosen)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showDeveloperDialog) {
        DeveloperInfoDialog(
            appVersion = appVersion,
            onShareApp = { shareApp(context) },
            onOpenStore = { openAppStore(context) },
            onDismiss = { showDeveloperDialog = false }
        )
    }
}

private fun appStoreUrl(context: Context): String =
    "https://play.google.com/store/apps/details?id=${context.packageName}"

private fun shareApp(context: Context) {
    val message = context.getString(R.string.share_app_message, appStoreUrl(context))
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, message)
    }
    val chooser = Intent.createChooser(
        sendIntent,
        context.getString(R.string.share_app_chooser_title)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}

private fun openAppStore(context: Context) {
    val packageName = context.packageName
    val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(appStoreUrl(context))).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(marketIntent)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(webIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.msg_store_unavailable),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}

@Composable
private fun DeveloperInfoDialog(
    appVersion: String,
    onShareApp: () -> Unit,
    onOpenStore: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("developer_info_dialog"),
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientAppBadge(size = 42.dp, cornerRadius = 13.dp, iconSize = 22.dp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.developer_dialog_title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Text(
                        text = stringResource(R.string.developer_name),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DeveloperInfoLine(
                            label = stringResource(R.string.developer_label_studio),
                            value = stringResource(R.string.developer_name)
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        DeveloperInfoLine(
                            label = stringResource(R.string.developer_label_app),
                            value = stringResource(R.string.app_name)
                        )
                        if (appVersion.isNotBlank()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            DeveloperInfoLine(
                                label = stringResource(R.string.developer_label_version),
                                value = "v$appVersion",
                                monospace = true
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        DeveloperInfoLine(
                            label = stringResource(R.string.developer_label_engine),
                            value = stringResource(R.string.developer_engine_value)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.developer_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onShareApp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("developer_share_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_share),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onOpenStore,
                        modifier = Modifier
                            .weight(1.15f)
                            .heightIn(min = 48.dp)
                            .testTag("developer_store_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_open_store),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("developer_dialog_close_button")
            ) {
                Text(text = stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun DeveloperInfoLine(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.labelMedium.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold
                )
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsHeroCard(
    appVersion: String,
    totalFiles: Int,
    usedSpaceLabel: String,
    maxConcurrentDownloads: Int,
    onOpenEngineDiagnostics: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val heroGradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            MaterialTheme.colorScheme.surfaceContainerHigh
        )
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_hero_card"),
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        tonalElevation = 2.dp,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroGradient)
                .drawBehind {
                    drawCircle(
                        color = primary.copy(alpha = 0.10f),
                        radius = size.minDimension * 0.62f,
                        center = Offset(x = size.width * 0.92f, y = size.height * 0.08f)
                    )
                    drawCircle(
                        color = tertiary.copy(alpha = 0.08f),
                        radius = size.minDimension * 0.42f,
                        center = Offset(x = size.width * 0.10f, y = size.height * 0.95f)
                    )
                }
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GradientAppBadge(
                    size = 52.dp,
                    cornerRadius = 16.dp,
                    iconSize = 28.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (appVersion.isNotBlank()) {
                            "v$appVersion · ${stringResource(R.string.app_subtitle_local)}"
                        } else {
                            stringResource(R.string.app_subtitle_local)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onOpenEngineDiagnostics)
                        .testTag("settings_hero_engine_chip"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = stringResource(R.string.settings_engine_local_chip),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Live stats strip
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroStatItem(
                        label = stringResource(R.string.settings_stat_files),
                        value = totalFiles.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    VerticalDivider(
                        modifier = Modifier.height(30.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    HeroStatItem(
                        label = stringResource(R.string.settings_stat_used),
                        value = usedSpaceLabel,
                        modifier = Modifier.weight(1.2f)
                    )
                    VerticalDivider(
                        modifier = Modifier.height(30.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    HeroStatItem(
                        label = stringResource(R.string.settings_stat_parallel),
                        value = stringResource(
                            R.string.settings_concurrency_value,
                            maxConcurrentDownloads
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    iconTint: Color,
    iconContainer: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    valuePill: String? = null,
    monospacePill: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsIconBadge(
            icon = icon,
            tint = iconTint,
            containerColor = iconContainer
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!valuePill.isNullOrBlank()) {
            ValuePillBadge(
                text = valuePill,
                monospace = monospacePill
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ValuePillBadge(
    text: String,
    monospace: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = text,
            style = if (monospace) {
                MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Medium
                )
            },
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = 128.dp)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    tint: Color,
    containerColor: Color
) {
    Surface(
        modifier = Modifier.size(42.dp),
        shape = RoundedCornerShape(13.dp),
        color = containerColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

@Composable
private fun <T> SingleChoicePickerDialog(
    title: String,
    options: List<Triple<T, String, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.SemiBold
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { (value, label, tag) ->
                    val isSelected = value == selected
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            Color.Transparent
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelect(value) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag(tag),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text(text = stringResource(R.string.action_close))
            }
        }
    )
}
