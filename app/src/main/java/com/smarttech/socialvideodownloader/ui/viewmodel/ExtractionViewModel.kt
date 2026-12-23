package com.smarttech.socialvideodownloader.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.domain.model.FormatCategory
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.repository.VideoExtractionRepository
import com.smarttech.socialvideodownloader.ui.state.ExtractionScreenState
import com.smarttech.socialvideodownloader.ui.state.ExtractionUiState
import com.smarttech.socialvideodownloader.utils.UrlValidationResult
import com.smarttech.socialvideodownloader.utils.UrlValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ExtractionViewModel(
    private val repository: VideoExtractionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExtractionUiState())
    val uiState: StateFlow<ExtractionUiState> = _uiState.asStateFlow()

    private var activeExtractionJob: Job? = null
    private var autoOpenOnNextSuccess: Boolean = false

    fun onUrlChanged(newUrl: String) {
        _uiState.update { state ->
            state.copy(
                urlInput = newUrl,
                inlineUrlError = false
            )
        }
    }

    fun onPasteUrl(pastedText: String) {
        val cleaned = pastedText.trim()
        if (cleaned.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    urlInput = cleaned,
                    inlineUrlError = false
                )
            }
        }
    }

    fun onClearUrl() {
        _uiState.update {
            it.copy(
                urlInput = "",
                inlineUrlError = false
            )
        }
    }

    /**
     * Handles an incoming shared text payload from the Android Share Sheet (ACTION_SEND).
     * Extracts the first valid public HTTP(S) URL, populates the input field, starts metadata
     * extraction, and requests the Download Options sheet to open automatically upon success.
     *
     * @return true if a valid URL was extracted and extraction started; false otherwise.
     */
    fun onSharedUrlReceived(rawSharedText: String): Boolean {
        val extractedUrl = UrlValidator.extractFirstUrl(rawSharedText) ?: return false
        _uiState.update {
            it.copy(
                urlInput = extractedUrl,
                inlineUrlError = false,
                openDownloadSheetOnSuccess = false
            )
        }
        startAnalysis(autoOpenDownloadSheet = true)
        return true
    }

    fun consumeAutoOpenDownloadSheet() {
        _uiState.update { it.copy(openDownloadSheetOnSuccess = false) }
    }

    /**
     * Populates the URL input field when opening the full app from the share popup sheet.
     * Cancels any active extraction and leaves the screen idle so the user clearly sees the link.
     */
    fun onPrefillUrl(rawUrl: String): Boolean {
        val cleaned = UrlValidator.extractFirstUrl(rawUrl)
            ?: rawUrl.trim().takeIf { it.isNotEmpty() }
            ?: return false
        autoOpenOnNextSuccess = false
        activeExtractionJob?.cancel()
        activeExtractionJob = null
        _uiState.update {
            it.copy(
                urlInput = cleaned,
                inlineUrlError = false,
                openDownloadSheetOnSuccess = false,
                selectedVideoFormat = null,
                selectedAudioFormat = null,
                screenState = ExtractionScreenState.Idle
            )
        }
        return true
    }

    fun onAnalyzeClick() {
        startAnalysis(autoOpenDownloadSheet = false)
    }

    private fun startAnalysis(autoOpenDownloadSheet: Boolean) {
        autoOpenOnNextSuccess = autoOpenDownloadSheet
        val currentUrl = _uiState.value.urlInput.trim()
        when (UrlValidator.validate(currentUrl)) {
            is UrlValidationResult.Invalid -> {
                autoOpenOnNextSuccess = false
                _uiState.update {
                    it.copy(
                        inlineUrlError = true,
                        openDownloadSheetOnSuccess = false,
                        screenState = ExtractionScreenState.Error(
                            code = ExtractionErrorCode.INVALID_URL,
                            retryable = false
                        )
                    )
                }
                return
            }
            is UrlValidationResult.Valid -> Unit
        }

        activeExtractionJob?.cancel()
        activeExtractionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    inlineUrlError = false,
                    screenState = ExtractionScreenState.Loading,
                    selectedVideoFormat = null,
                    selectedAudioFormat = null,
                    openDownloadSheetOnSuccess = false
                )
            }

            try {
                when (val result = repository.extractVideoInfo(currentUrl)) {
                    is ExtractionResult.Success -> {
                        val info = result.videoInfo
                        val shouldAutoOpen = autoOpenOnNextSuccess
                        autoOpenOnNextSuccess = false

                        val defaultTab = when {
                            info.videoWithAudioFormats.isNotEmpty() -> FormatCategory.VIDEO_AND_AUDIO
                            info.videoOnlyFormats.isNotEmpty() -> FormatCategory.VIDEO_ONLY
                            else -> FormatCategory.AUDIO_ONLY
                        }

                        var chosenVideo: VideoFormat? = null
                        var chosenAudio: VideoFormat? = null
                        if (shouldAutoOpen) {
                            val bestProgressive = info.videoWithAudioFormats.firstOrNull()
                            if (bestProgressive != null) {
                                chosenVideo = bestProgressive
                            } else {
                                val bestVideoOnly = info.videoOnlyFormats.firstOrNull()
                                val bestAudioOnly = info.audioOnlyFormats.firstOrNull()
                                if (bestVideoOnly != null) {
                                    chosenVideo = bestVideoOnly
                                    chosenAudio = bestAudioOnly
                                } else if (bestAudioOnly != null) {
                                    chosenAudio = bestAudioOnly
                                }
                            }
                        }

                        _uiState.update {
                            it.copy(
                                screenState = ExtractionScreenState.Success(info),
                                activeCategory = defaultTab,
                                selectedVideoFormat = chosenVideo,
                                selectedAudioFormat = chosenAudio,
                                openDownloadSheetOnSuccess = shouldAutoOpen &&
                                    (chosenVideo != null || chosenAudio != null),
                                engineStatus = info.engineStatus.takeIf { s -> s.ytDlpVersion != null }
                                    ?: it.engineStatus
                            )
                        }
                    }
                    is ExtractionResult.Error -> {
                        autoOpenOnNextSuccess = false
                        if (result.code == ExtractionErrorCode.CANCELLED) {
                            _uiState.update {
                                it.copy(
                                    screenState = ExtractionScreenState.Idle,
                                    openDownloadSheetOnSuccess = false
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    screenState = ExtractionScreenState.Error(
                                        code = result.code,
                                        technicalDetail = result.technicalDetail,
                                        retryable = result.retryable
                                    ),
                                    openDownloadSheetOnSuccess = false
                                )
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                autoOpenOnNextSuccess = false
                _uiState.update {
                    it.copy(
                        screenState = ExtractionScreenState.Error(
                            code = ExtractionErrorCode.EXTRACTION_FAILED,
                            technicalDetail = e::class.java.simpleName,
                            retryable = true
                        ),
                        openDownloadSheetOnSuccess = false
                    )
                }
            }
        }
    }

    fun onCancelExtraction() {
        autoOpenOnNextSuccess = false
        activeExtractionJob?.cancel()
        activeExtractionJob = null
        _uiState.update { state ->
            if (state.screenState is ExtractionScreenState.Loading) {
                state.copy(
                    screenState = ExtractionScreenState.Idle,
                    openDownloadSheetOnSuccess = false
                )
            } else {
                state.copy(openDownloadSheetOnSuccess = false)
            }
        }
    }

    fun onSelectCategory(category: FormatCategory) {
        _uiState.update { it.copy(activeCategory = category) }
    }

    fun onSelectFormat(format: VideoFormat) {
        _uiState.update { state ->
            when (format.category) {
                FormatCategory.VIDEO_AND_AUDIO -> {
                    val same = state.selectedVideoFormat?.formatId == format.formatId
                    state.copy(
                        selectedVideoFormat = if (same) null else format,
                        selectedAudioFormat = null
                    )
                }
                FormatCategory.VIDEO_ONLY -> {
                    val same = state.selectedVideoFormat?.formatId == format.formatId
                    // Keep any paired audio-only selection if switching between video-only formats
                    val preservedAudio = if (state.selectedVideoFormat?.category == FormatCategory.VIDEO_AND_AUDIO) {
                        null
                    } else {
                        state.selectedAudioFormat
                    }
                    state.copy(
                        selectedVideoFormat = if (same) null else format,
                        selectedAudioFormat = if (same) preservedAudio else preservedAudio
                    )
                }
                FormatCategory.AUDIO_ONLY -> {
                    val same = state.selectedAudioFormat?.formatId == format.formatId
                    // If user had a progressive video selected, clear it when choosing audio-only
                    val preservedVideo = if (state.selectedVideoFormat?.category == FormatCategory.VIDEO_ONLY) {
                        state.selectedVideoFormat
                    } else {
                        null
                    }
                    state.copy(
                        selectedVideoFormat = preservedVideo,
                        selectedAudioFormat = if (same) null else format
                    )
                }
                FormatCategory.UNKNOWN -> state
            }
        }
    }

    /**
     * Selects a format exclusively for quick share popups:
     * - Progressive video clears separate audio
     * - Video-only auto-pairs the best available audio-only stream
     * - Audio-only clears any selected video stream so it downloads audio only
     */
    fun onPickExclusiveFormat(format: VideoFormat) {
        _uiState.update { state ->
            val info = (state.screenState as? ExtractionScreenState.Success)?.videoInfo
            when (format.category) {
                FormatCategory.VIDEO_AND_AUDIO -> state.copy(
                    selectedVideoFormat = format,
                    selectedAudioFormat = null
                )
                FormatCategory.VIDEO_ONLY -> state.copy(
                    selectedVideoFormat = format,
                    selectedAudioFormat = state.selectedAudioFormat
                        ?: info?.audioOnlyFormats?.firstOrNull()
                )
                FormatCategory.AUDIO_ONLY -> state.copy(
                    selectedVideoFormat = null,
                    selectedAudioFormat = format
                )
                FormatCategory.UNKNOWN -> state
            }
        }
    }

    fun onClearSelection() {
        _uiState.update {
            it.copy(
                selectedVideoFormat = null,
                selectedAudioFormat = null
            )
        }
    }

    fun onOpenDiagnosticsSheet() {
        _uiState.update { it.copy(showDiagnosticsSheet = true) }
        viewModelScope.launch {
            val status = repository.getEngineStatus()
            _uiState.update { it.copy(engineStatus = status) }
        }
    }

    fun onDismissDiagnosticsSheet() {
        _uiState.update { it.copy(showDiagnosticsSheet = false) }
    }

    fun onOpenSettingsDialog() {
        _uiState.update { it.copy(showSettingsDialog = true) }
    }

    fun onDismissSettingsDialog() {
        _uiState.update { it.copy(showSettingsDialog = false) }
    }

    class Factory(
        private val repository: VideoExtractionRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ExtractionViewModel(repository) as T
        }
    }
}
