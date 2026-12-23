package com.smarttech.socialvideodownloader

import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.domain.model.FormatCategory
import com.smarttech.socialvideodownloader.domain.model.FormatSelection
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.domain.repository.VideoExtractionRepository
import com.smarttech.socialvideodownloader.ui.state.ExtractionScreenState
import com.smarttech.socialvideodownloader.ui.viewmodel.ExtractionViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExtractionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fakeRepo(handler: suspend (String) -> ExtractionResult): VideoExtractionRepository =
        object : VideoExtractionRepository {
            override suspend fun extractVideoInfo(url: String): ExtractionResult = handler(url)
            override suspend fun getEngineStatus(): EngineStatus = EngineStatus(
                pythonVersion = "3.11.2",
                ytDlpAvailable = true,
                ytDlpVersion = "2026.12.12"
            )
        }

    @Test
    fun `invalid url sets inline error without calling repository`() = runTest {
        var repoCalled = false
        val vm = ExtractionViewModel(fakeRepo {
            repoCalled = true
            ExtractionResult.Error(ExtractionErrorCode.EXTRACTION_FAILED)
        })

        vm.onUrlChanged("not-a-valid-url")
        vm.onAnalyzeClick()
        advanceUntilIdle()

        assertEquals(false, repoCalled)
        assertTrue(vm.uiState.value.inlineUrlError)
        val screenState = vm.uiState.value.screenState
        assertTrue(screenState is ExtractionScreenState.Error)
        assertEquals(ExtractionErrorCode.INVALID_URL, (screenState as ExtractionScreenState.Error).code)
    }

    @Test
    fun `successful extraction populates formats and builds FFmpeg-ready pairing selection`() = runTest {
        val progressive = VideoFormat(
            formatId = "22",
            ext = "mp4",
            height = 720,
            vcodec = "avc1",
            acodec = "mp4a"
        )
        val videoOnly = VideoFormat(
            formatId = "137",
            ext = "mp4",
            height = 1080,
            vcodec = "avc1",
            acodec = null
        )
        val audioOnly = VideoFormat(
            formatId = "140",
            ext = "m4a",
            vcodec = null,
            acodec = "mp4a",
            abrKbps = 128.0
        )
        val info = VideoInfo(
            title = "Demo",
            thumbnailUrl = "https://example.com/t.jpg",
            durationSeconds = 90,
            uploader = "Author",
            extractor = "Example",
            formats = listOf(progressive, videoOnly, audioOnly)
        )

        val vm = ExtractionViewModel(fakeRepo { ExtractionResult.Success(info) })
        vm.onUrlChanged("https://example.com/watch?v=demo")
        vm.onAnalyzeClick()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.screenState is ExtractionScreenState.Success)
        assertEquals(FormatCategory.VIDEO_AND_AUDIO, vm.uiState.value.activeCategory)

        // Pick video-only + audio-only -> prepares FFmpeg merge pair
        vm.onSelectFormat(videoOnly)
        vm.onSelectFormat(audioOnly)
        val selection = vm.uiState.value.currentSelection
        assertTrue(selection is FormatSelection.VideoWithAudioPair)
        val pair = selection as FormatSelection.VideoWithAudioPair
        assertEquals("137", pair.video.formatId)
        assertEquals("140", pair.audio?.formatId)

        // Picking a progressive stream replaces the separate pair cleanly
        vm.onSelectFormat(progressive)
        assertTrue(vm.uiState.value.currentSelection is FormatSelection.ProgressiveVideo)
    }

    @Test
    fun `error result transitions state accurately`() = runTest {
        val vm = ExtractionViewModel(
            fakeRepo {
                ExtractionResult.Error(
                    code = ExtractionErrorCode.VIDEO_PRIVATE_OR_UNAVAILABLE,
                    retryable = false
                )
            }
        )
        vm.onUrlChanged("https://example.com/private-video")
        vm.onAnalyzeClick()
        advanceUntilIdle()

        val state = vm.uiState.value.screenState
        assertTrue(state is ExtractionScreenState.Error)
        assertEquals(
            ExtractionErrorCode.VIDEO_PRIVATE_OR_UNAVAILABLE,
            (state as ExtractionScreenState.Error).code
        )
    }

    @Test
    fun `shared url extracts link selects best progressive format and triggers auto open`() = runTest {
        val lowProg = VideoFormat(formatId = "18", ext = "mp4", height = 360, vcodec = "avc1", acodec = "mp4a")
        val highProg = VideoFormat(formatId = "22", ext = "mp4", height = 720, vcodec = "avc1", acodec = "mp4a")
        val info = VideoInfo(
            title = "Shared Clip",
            thumbnailUrl = null,
            durationSeconds = 30,
            uploader = "Creator",
            extractor = "TikTok",
            formats = listOf(lowProg, highProg)
        )
        var capturedUrl: String? = null
        val vm = ExtractionViewModel(fakeRepo { url ->
            capturedUrl = url
            ExtractionResult.Success(info)
        })

        val accepted = vm.onSharedUrlReceived("شاهد المقطع https://vm.tiktok.com/ZMabc123/!")
        assertTrue(accepted)
        advanceUntilIdle()

        assertEquals("https://vm.tiktok.com/ZMabc123/", capturedUrl)
        assertEquals("https://vm.tiktok.com/ZMabc123/", vm.uiState.value.urlInput)
        assertTrue(vm.uiState.value.openDownloadSheetOnSuccess)
        val selection = vm.uiState.value.currentSelection
        assertTrue(selection is FormatSelection.ProgressiveVideo)
        assertEquals("22", (selection as FormatSelection.ProgressiveVideo).video.formatId)

        vm.consumeAutoOpenDownloadSheet()
        assertFalse(vm.uiState.value.openDownloadSheetOnSuccess)
    }

    @Test
    fun `shared url pairs best video-only with best audio-only when no progressive format exists`() = runTest {
        val video1080 = VideoFormat(formatId = "137", ext = "mp4", height = 1080, vcodec = "avc1", acodec = null)
        val audio128 = VideoFormat(formatId = "140", ext = "m4a", vcodec = null, acodec = "mp4a", abrKbps = 128.0)
        val info = VideoInfo(
            title = "HD Clip",
            thumbnailUrl = null,
            durationSeconds = 60,
            uploader = "Channel",
            extractor = "YouTube",
            formats = listOf(video1080, audio128)
        )
        val vm = ExtractionViewModel(fakeRepo { ExtractionResult.Success(info) })

        assertTrue(vm.onSharedUrlReceived("https://youtu.be/dQw4w9WgXcQ"))
        advanceUntilIdle()

        assertTrue(vm.uiState.value.openDownloadSheetOnSuccess)
        val selection = vm.uiState.value.currentSelection
        assertTrue(selection is FormatSelection.VideoWithAudioPair)
        val pair = selection as FormatSelection.VideoWithAudioPair
        assertEquals("137", pair.video.formatId)
        assertEquals("140", pair.audio?.formatId)
    }

    @Test
    fun `shared text without valid url returns false and does not call repository`() = runTest {
        var called = false
        val vm = ExtractionViewModel(fakeRepo {
            called = true
            ExtractionResult.Error(ExtractionErrorCode.EXTRACTION_FAILED)
        })

        assertFalse(vm.onSharedUrlReceived("no link here http://127.0.0.1/local"))
        advanceUntilIdle()

        assertFalse(called)
        assertFalse(vm.uiState.value.openDownloadSheetOnSuccess)
    }

    @Test
    fun `onPickExclusiveFormat switches cleanly between HD merge audio-only and progressive`() = runTest {
        val prog = VideoFormat(formatId = "22", ext = "mp4", height = 720, vcodec = "avc1", acodec = "mp4a")
        val videoOnly = VideoFormat(formatId = "137", ext = "mp4", height = 1080, vcodec = "avc1", acodec = null)
        val audioOnly = VideoFormat(formatId = "140", ext = "m4a", vcodec = null, acodec = "mp4a", abrKbps = 128.0)
        val info = VideoInfo(
            title = "Popup Clip",
            thumbnailUrl = null,
            durationSeconds = 45,
            uploader = "Author",
            extractor = "TikTok",
            formats = listOf(prog, videoOnly, audioOnly)
        )
        val vm = ExtractionViewModel(fakeRepo { ExtractionResult.Success(info) })
        assertTrue(vm.onSharedUrlReceived("https://vm.tiktok.com/ZMtest123/"))
        advanceUntilIdle()

        vm.onPickExclusiveFormat(videoOnly)
        assertTrue(vm.uiState.value.currentSelection is FormatSelection.VideoWithAudioPair)
        assertEquals("140", (vm.uiState.value.currentSelection as FormatSelection.VideoWithAudioPair).audio?.formatId)

        vm.onPickExclusiveFormat(audioOnly)
        assertTrue(vm.uiState.value.currentSelection is FormatSelection.AudioOnly)
        assertEquals("140", (vm.uiState.value.currentSelection as FormatSelection.AudioOnly).audio.formatId)

        vm.onPickExclusiveFormat(prog)
        assertTrue(vm.uiState.value.currentSelection is FormatSelection.ProgressiveVideo)
        assertEquals("22", (vm.uiState.value.currentSelection as FormatSelection.ProgressiveVideo).video.formatId)
    }
}
