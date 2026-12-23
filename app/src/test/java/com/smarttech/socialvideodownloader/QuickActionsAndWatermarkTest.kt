package com.smarttech.socialvideodownloader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadRequestSpec
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.downloader.engine.DownloadFormatPlanner
import com.smarttech.socialvideodownloader.ui.components.VideoQuickActionsBar
import com.smarttech.socialvideodownloader.ui.theme.SocialVideoDownloaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuickActionsAndWatermarkTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `isWatermarked distinguishes watermarked streams from clean ones accurately`() {
        val wmNote = VideoFormat(formatId = "download", ext = "mp4", formatNote = "watermarked", vcodec = "h264", acodec = "aac")
        val wmId = VideoFormat(formatId = "play_addr_wm", ext = "mp4", vcodec = "h264", acodec = "aac")
        val cleanNoWm = VideoFormat(formatId = "bytevc1", ext = "mp4", formatNote = "no watermark", vcodec = "h264", acodec = "aac")
        val cleanNoWmUnderscore = VideoFormat(formatId = "play_no_watermark", ext = "mp4", vcodec = "h264", acodec = "aac")
        val cleanWmv = VideoFormat(formatId = "18", ext = "wmv", formatNote = "standard", vcodec = "wmv", acodec = "wma")

        assertTrue(wmNote.isWatermarked)
        assertTrue(wmId.isWatermarked)
        assertFalse(cleanNoWm.isWatermarked)
        assertFalse(cleanNoWmUnderscore.isWatermarked)
        assertFalse(cleanWmv.isWatermarked)
    }

    @Test
    fun `planner builds clean video, audio, and conditional watermark specs`() {
        val cleanProg = VideoFormat(formatId = "clean_720", ext = "mp4", height = 720, vcodec = "h264", acodec = "aac", formatNote = "no watermark")
        val wmProg = VideoFormat(formatId = "wm_720", ext = "mp4", height = 720, vcodec = "h264", acodec = "aac", formatNote = "watermarked")
        val audio = VideoFormat(formatId = "a_128", ext = "m4a", abrKbps = 128.0, acodec = "mp4a")

        val withWm = VideoInfo(
            title = "TikTok Clip",
            thumbnailUrl = null,
            durationSeconds = 20,
            uploader = "@user",
            extractor = "TikTok",
            formats = listOf(wmProg, cleanProg, audio)
        )
        val withoutWm = withWm.copy(formats = listOf(cleanProg, audio))

        val vSpec = DownloadFormatPlanner.buildQuickVideoSpec("https://tiktok.com/v/1", withWm, ffmpegAvailable = false)
        val aSpec = DownloadFormatPlanner.buildQuickAudioSpec("https://tiktok.com/v/1", withWm, ffmpegAvailable = false)
        val wmSpec = DownloadFormatPlanner.buildQuickWatermarkSpec("https://tiktok.com/v/1", withWm, ffmpegAvailable = false)

        assertEquals("clean_720", vSpec?.primaryFormat?.formatId)
        assertEquals(DownloadFormatMode.PROGRESSIVE, vSpec?.formatMode)
        assertEquals("a_128", aSpec?.primaryFormat?.formatId)
        assertEquals(DownloadFormatMode.AUDIO_ONLY, aSpec?.formatMode)
        assertEquals("wm_720", wmSpec?.primaryFormat?.formatId)
        assertNull(DownloadFormatPlanner.buildQuickWatermarkSpec("https://tiktok.com/v/1", withoutWm, ffmpegAvailable = false))
    }

    @Test
    fun `quick actions bar hides watermark button when unsupported and shows it when supported`() {
        val cleanProg = VideoFormat(formatId = "clean_720", ext = "mp4", height = 720, vcodec = "h264", acodec = "aac")
        val wmProg = VideoFormat(formatId = "wm_720", ext = "mp4", height = 720, vcodec = "h264", acodec = "aac", formatNote = "watermarked")
        val audio = VideoFormat(formatId = "a_128", ext = "m4a", abrKbps = 128.0, acodec = "mp4a")
        val info = VideoInfo(
            title = "Clip",
            thumbnailUrl = null,
            durationSeconds = 15,
            uploader = "@creator",
            extractor = "TikTok",
            formats = listOf(cleanProg, wmProg, audio)
        )

        var clickedSpec: DownloadRequestSpec? = null

        composeRule.setContent {
            SocialVideoDownloaderTheme(darkTheme = true, isArabic = true) {
                VideoQuickActionsBar(
                    videoSpec = DownloadFormatPlanner.buildQuickVideoSpec("https://tiktok.com/v/1", info, false),
                    audioSpec = DownloadFormatPlanner.buildQuickAudioSpec("https://tiktok.com/v/1", info, false),
                    watermarkSpec = DownloadFormatPlanner.buildQuickWatermarkSpec("https://tiktok.com/v/1", info, false),
                    onDownloadClick = { clickedSpec = it }
                )
            }
        }

        composeRule.onNodeWithTag("quick_download_video_button").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_download_audio_button").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_download_watermark_button").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_download_watermark_button").performClick()

        assertNotNull(clickedSpec)
        assertEquals("wm_720", clickedSpec?.primaryFormat?.formatId)
    }

    @Test
    fun `quick actions bar omits watermark button when watermarkSpec is null`() {
        val cleanProg = VideoFormat(formatId = "22", ext = "mp4", height = 720, vcodec = "h264", acodec = "aac")
        val audio = VideoFormat(formatId = "140", ext = "m4a", abrKbps = 128.0, acodec = "mp4a")
        val info = VideoInfo(
            title = "YouTube Clip",
            thumbnailUrl = null,
            durationSeconds = 60,
            uploader = "Channel",
            extractor = "YouTube",
            formats = listOf(cleanProg, audio)
        )

        composeRule.setContent {
            SocialVideoDownloaderTheme(darkTheme = false, isArabic = false) {
                VideoQuickActionsBar(
                    videoSpec = DownloadFormatPlanner.buildQuickVideoSpec("https://youtube.com/watch?v=1", info, true),
                    audioSpec = DownloadFormatPlanner.buildQuickAudioSpec("https://youtube.com/watch?v=1", info, true),
                    watermarkSpec = null,
                    onDownloadClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("quick_download_video_button").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_download_audio_button").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_download_watermark_button").assertDoesNotExist()
    }
}
