package com.smarttech.socialvideodownloader.ui.state

import com.smarttech.socialvideodownloader.domain.model.EngineStatus
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.FormatCategory
import com.smarttech.socialvideodownloader.domain.model.FormatSelection
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo

sealed class ExtractionScreenState {
    data object Idle : ExtractionScreenState()
    data object Loading : ExtractionScreenState()
    data class Success(val videoInfo: VideoInfo) : ExtractionScreenState()
    data class Error(
        val code: ExtractionErrorCode,
        val technicalDetail: String? = null,
        val retryable: Boolean = false
    ) : ExtractionScreenState()
}

data class ExtractionUiState(
    val urlInput: String = "",
    val inlineUrlError: Boolean = false,
    val screenState: ExtractionScreenState = ExtractionScreenState.Idle,
    val activeCategory: FormatCategory = FormatCategory.VIDEO_AND_AUDIO,
    val selectedVideoFormat: VideoFormat? = null,
    val selectedAudioFormat: VideoFormat? = null,
    val engineStatus: EngineStatus? = null,
    val showDiagnosticsSheet: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val openDownloadSheetOnSuccess: Boolean = false
) {
    /**
     * Derives the FFmpeg-compatible FormatSelection plan from current picked streams.
     */
    val currentSelection: FormatSelection?
        get() {
            val video = selectedVideoFormat
            val audio = selectedAudioFormat
            return when {
                video != null && video.category == FormatCategory.VIDEO_AND_AUDIO ->
                    FormatSelection.ProgressiveVideo(video)
                video != null && video.category == FormatCategory.VIDEO_ONLY ->
                    FormatSelection.VideoWithAudioPair(video = video, audio = audio)
                audio != null ->
                    FormatSelection.AudioOnly(audio)
                else -> null
            }
        }
}
