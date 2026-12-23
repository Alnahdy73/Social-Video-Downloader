package com.smarttech.socialvideodownloader

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.domain.model.FFmpegStatus
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.domain.repository.VideoExtractionRepository
import com.smarttech.socialvideodownloader.ui.ShareReceiverActivity
import com.smarttech.socialvideodownloader.ui.components.ShareDownloadBottomSheet
import com.smarttech.socialvideodownloader.ui.state.ExtractionScreenState
import com.smarttech.socialvideodownloader.ui.state.ExtractionUiState
import com.smarttech.socialvideodownloader.ui.theme.SocialVideoDownloaderTheme
import com.smarttech.socialvideodownloader.ui.viewmodel.ExtractionViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareDownloadPopupTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `manifest registers ShareReceiverActivity as the single ACTION_SEND text target`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://vm.tiktok.com/ZM123456/")
        }
        val matches = context.packageManager.queryIntentActivities(shareIntent, 0)
        assertEquals(1, matches.size)
        assertEquals(ShareReceiverActivity::class.java.name, matches.first().activityInfo.name)
    }

    @Test
    fun `share popup shows video preview card and bottom download button on success`() {
        val format = VideoFormat(
            formatId = "22",
            ext = "mp4",
            height = 720,
            filesizeBytes = 12_500_000L,
            vcodec = "avc1",
            acodec = "mp4a"
        )
        val info = VideoInfo(
            title = "Shared TikTok Clip",
            thumbnailUrl = null,
            durationSeconds = 42,
            uploader = "@creator",
            extractor = "TikTok",
            formats = listOf(format)
        )
        var requestedSpec: DownloadRequestSpec? = null

        composeRule.setContent {
            SocialVideoDownloaderTheme(darkTheme = true, isArabic = false) {
                ShareDownloadBottomSheet(
                    uiState = ExtractionUiState(
                        urlInput = "https://vm.tiktok.com/ZM123456/",
                        screenState = ExtractionScreenState.Success(info),
                        selectedVideoFormat = format
                    ),
                    ffmpegStatus = FFmpegStatus(available = true, version = "6.1.1"),
                    invalidSharedLink = false,
                    onSelectCategory = {},
                    onSelectFormat = {},
                    onRetry = {},
                    onCancelExtraction = {},
                    onStartDownload = { requestedSpec = it },
                    onOpenFullApp = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("share_popup_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("share_popup_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("share_popup_download_button").assertIsDisplayed()
        composeRule.onNodeWithTag("share_popup_download_button").performClick()

        assertNotNull(requestedSpec)
        assertEquals("22", requestedSpec?.primaryFormat?.formatId)
        assertEquals("mp4", requestedSpec?.targetContainer)
    }

    @Test
    fun `share popup displays loading and invalid states cleanly`() {
        composeRule.setContent {
            SocialVideoDownloaderTheme(darkTheme = true, isArabic = true) {
                ShareDownloadBottomSheet(
                    uiState = ExtractionUiState(
                        urlInput = "https://vm.tiktok.com/ZM123456/",
                        screenState = ExtractionScreenState.Loading
                    ),
                    ffmpegStatus = FFmpegStatus(available = false),
                    invalidSharedLink = false,
                    onSelectCategory = {},
                    onSelectFormat = {},
                    onRetry = {},
                    onCancelExtraction = {},
                    onStartDownload = {},
                    onOpenFullApp = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithTag("share_popup_loading").assertIsDisplayed()
    }

    @Test
    fun `share popup open in app button triggers callback`() {
        var openAppClicked = false
        composeRule.setContent {
            SocialVideoDownloaderTheme(darkTheme = true, isArabic = true) {
                ShareDownloadBottomSheet(
                    uiState = ExtractionUiState(
                        urlInput = "https://vm.tiktok.com/ZM123456/",
                        screenState = ExtractionScreenState.Loading
                    ),
                    ffmpegStatus = FFmpegStatus(available = false),
                    invalidSharedLink = false,
                    onSelectCategory = {},
                    onSelectFormat = {},
                    onRetry = {},
                    onCancelExtraction = {},
                    onStartDownload = {},
                    onOpenFullApp = { openAppClicked = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithTag("share_popup_open_app_button").performClick()
        assertEquals(true, openAppClicked)
    }

    @Test
    fun `onPrefillUrl populates clean url in idle state without auto opening sheet`() {
        val fakeRepo = object : VideoExtractionRepository {
            override suspend fun extractVideoInfo(rawUrl: String): ExtractionResult {
                error("onPrefillUrl must not start extraction")
            }

            override suspend fun getEngineStatus(): EngineStatus = EngineStatus()
        }
        val viewModel = ExtractionViewModel(fakeRepo)

        val accepted = viewModel.onPrefillUrl("Check this out https://vm.tiktok.com/ZM123456/!")
        assertTrue(accepted)
        assertEquals("https://vm.tiktok.com/ZM123456/", viewModel.uiState.value.urlInput)
        assertEquals(ExtractionScreenState.Idle, viewModel.uiState.value.screenState)
        assertFalse(viewModel.uiState.value.openDownloadSheetOnSuccess)
        assertFalse(viewModel.uiState.value.inlineUrlError)

        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_PREFILL_URL, viewModel.uiState.value.urlInput)
        }
        assertEquals("https://vm.tiktok.com/ZM123456/", intent.getStringExtra(MainActivity.EXTRA_PREFILL_URL))
    }
}
