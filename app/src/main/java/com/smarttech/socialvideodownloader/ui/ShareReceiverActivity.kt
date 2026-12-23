package com.smarttech.socialvideodownloader.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.smarttech.socialvideodownloader.SocialVideoDownloaderApp
import com.smarttech.socialvideodownloader.data.preferences.AppLanguage
import com.smarttech.socialvideodownloader.data.preferences.AppThemeMode
import com.smarttech.socialvideodownloader.data.preferences.UserPreferences
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.ui.components.ShareDownloadBottomSheet
import com.smarttech.socialvideodownloader.ui.theme.SocialVideoDownloaderTheme
import com.smarttech.socialvideodownloader.ui.viewmodel.DownloadEvent
import com.smarttech.socialvideodownloader.ui.viewmodel.DownloadViewModel
import com.smarttech.socialvideodownloader.ui.viewmodel.ExtractionViewModel
import java.util.Locale

/**
 * Translucent popup Activity registered for Android Share Sheet (ACTION_SEND text/plain).
 * Displays a bottom sheet directly over TikTok, YouTube, Instagram, or any video app, showing
 * live extraction progress, a video thumbnail preview card, quality options, and a pinned
 * Download button at the bottom.
 */
class ShareReceiverActivity : ComponentActivity() {

    private val appContainer by lazy {
        (application as SocialVideoDownloaderApp).container
    }

    private val extractionViewModel: ExtractionViewModel by viewModels {
        ExtractionViewModel.Factory(appContainer.videoExtractionRepository)
    }

    private val downloadViewModel: DownloadViewModel by viewModels {
        DownloadViewModel.Factory(
            downloadRepository = appContainer.downloadManagerRepository,
            preferencesRepository = appContainer.userPreferencesRepository,
            ffmpegStreamMuxer = appContainer.ffmpegStreamMuxer
        )
    }

    private var invalidSharedLink by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        downloadViewModel.refreshFFmpegStatus()

        if (savedInstanceState == null) {
            handleIncomingShareIntent(intent)
        }

        setContent {
            val prefs by appContainer.userPreferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = UserPreferences())
            val extractionUiState by extractionViewModel.uiState.collectAsStateWithLifecycle()
            val downloadUiState by downloadViewModel.uiState.collectAsStateWithLifecycle()

            var pendingSpec by remember { mutableStateOf<DownloadRequestSpec?>(null) }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ ->
                pendingSpec?.let { spec ->
                    downloadViewModel.enqueueDownload(spec)
                    pendingSpec = null
                }
            }

            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (prefs.themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            val baseContext = LocalContext.current
            val locales = baseContext.resources.configuration.locales
            val systemLocale = if (!locales.isEmpty) locales[0] else Locale.getDefault()
            val targetLocale = when (prefs.language) {
                AppLanguage.SYSTEM -> systemLocale
                AppLanguage.ENGLISH -> Locale.forLanguageTag("en")
                AppLanguage.ARABIC -> Locale.forLanguageTag("ar")
            }
            val isArabic = targetLocale.language.equals("ar", ignoreCase = true)
            val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

            val localizedContext: Context = remember(baseContext, targetLocale) {
                val config = Configuration(baseContext.resources.configuration)
                config.setLocale(targetLocale)
                config.setLayoutDirection(targetLocale)
                baseContext.createConfigurationContext(config)
            }
            val localizedConfig: Configuration = remember(localizedContext) {
                localizedContext.resources.configuration
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                LocalLayoutDirection provides layoutDirection,
                LocalActivity provides this@ShareReceiverActivity,
                LocalActivityResultRegistryOwner provides this@ShareReceiverActivity,
                LocalOnBackPressedDispatcherOwner provides this@ShareReceiverActivity
            ) {
                LaunchedEffect(Unit) {
                    downloadViewModel.events.collect { event ->
                        when (event) {
                            DownloadEvent.Enqueued -> {
                                Toast.makeText(
                                    applicationContext,
                                    localizedContext.getString(R.string.msg_download_enqueued),
                                    Toast.LENGTH_SHORT
                                ).show()
                                finish()
                            }
                            DownloadEvent.Duplicate -> {
                                Toast.makeText(
                                    applicationContext,
                                    localizedContext.getString(R.string.msg_download_duplicate),
                                    Toast.LENGTH_SHORT
                                ).show()
                                finish()
                            }
                            DownloadEvent.Deleted -> Unit
                        }
                    }
                }

                val startDownloadWithPermission: (DownloadRequestSpec) -> Unit = { spec ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@ShareReceiverActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingSpec = spec
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        downloadViewModel.enqueueDownload(spec)
                    }
                }

                SocialVideoDownloaderTheme(
                    darkTheme = darkTheme,
                    isArabic = isArabic
                ) {
                    ShareDownloadBottomSheet(
                        uiState = extractionUiState,
                        ffmpegStatus = downloadUiState.ffmpegStatus,
                        invalidSharedLink = invalidSharedLink,
                        onSelectCategory = extractionViewModel::onSelectCategory,
                        onSelectFormat = extractionViewModel::onPickExclusiveFormat,
                        onRetry = extractionViewModel::onAnalyzeClick,
                        onCancelExtraction = extractionViewModel::onCancelExtraction,
                        onStartDownload = startDownloadWithPermission,
                        onOpenFullApp = {
                            val urlToForward = extractionUiState.urlInput.trim()
                                .ifBlank { extractSharedText(intent).orEmpty().trim() }
                            extractionViewModel.onCancelExtraction()
                            val openIntent = Intent(this@ShareReceiverActivity, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                                if (urlToForward.isNotBlank()) {
                                    putExtra(MainActivity.EXTRA_PREFILL_URL, urlToForward)
                                }
                            }
                            startActivity(openIntent)
                            finish()
                        },
                        onDismiss = {
                            extractionViewModel.onCancelExtraction()
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        downloadViewModel.refreshFFmpegStatus()
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        val sharedText = extractSharedText(intent)
        if (sharedText.isNullOrBlank()) {
            invalidSharedLink = true
            return
        }
        val accepted = extractionViewModel.onSharedUrlReceived(sharedText)
        invalidSharedLink = !accepted
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val mime = intent.type
        if (mime != null && !mime.startsWith("text/", ignoreCase = true)) return null
        val extraText = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (!extraText.isNullOrBlank()) return extraText
        val clipText = intent.clipData
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
        if (!clipText.isNullOrBlank()) return clipText
        return intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
    }
}
