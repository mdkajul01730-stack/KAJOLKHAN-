package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.audio.AudioImportDecoder
import com.example.audio.AudioMixer
import com.example.audio.RecordingLiveState
import com.example.audio.TtsVoiceGenerator
import com.example.audio.VoiceRecorderManager
import com.example.audio.WavAudioUtils
import com.example.data.local.AppDatabase
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoRepository
import com.example.face.FaceLandmarkDetector
import com.example.model.AudioEnvelope
import com.example.model.BackgroundMusicPreset
import com.example.model.CaptionFontStyle
import com.example.model.FaceLandmarksNormalized
import com.example.model.NormPoint
import com.example.model.TimedCaptionSegment
import com.example.model.TtsLanguageOption
import com.example.model.VideoAspectRatio
import com.example.model.VoiceSourceMode
import com.example.video.Mp4VideoExporter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class StudioUiState(
    val photoBitmap: Bitmap? = null,
    val landmarks: FaceLandmarksNormalized = FaceLandmarksNormalized(),
    val isDetectingFace: Boolean = false,
    val isAdjustingLandmarks: Boolean = false,
    val voiceMode: VoiceSourceMode = VoiceSourceMode.RECORD,
    val wavFile: File? = null,
    val mixedWavFile: File? = null,
    val audioDisplayName: String = "",
    val audioDurationMs: Long = 0L,
    val audioEnvelope: AudioEnvelope? = null,
    val wasAudioTrimmed: Boolean = false,
    val isAudioBusy: Boolean = false,
    val isMixingMusic: Boolean = false,
    val isAudioPlaying: Boolean = false,
    val ttsText: String = "",
    val ttsLanguageOption: TtsLanguageOption = TtsLanguageOption.AUTO,
    val ttsSpeechRate: Float = 1.0f,
    val syncTtsAsCaptions: Boolean = true,
    val timedCaptions: List<TimedCaptionSegment> = emptyList(),
    val musicPreset: BackgroundMusicPreset = BackgroundMusicPreset.NONE,
    val customMusicWavFile: File? = null,
    val customMusicName: String = "",
    val musicVolume: Float = 0.28f,
    val aspectRatio: VideoAspectRatio = VideoAspectRatio.PORTRAIT_9_16,
    val lipIntensity: Float = 1.0f,
    val enableHeadMotion: Boolean = true,
    val showWaveform: Boolean = true,
    val captionText: String = "",
    val captionFontStyle: CaptionFontStyle = CaptionFontStyle.HIND_SILIGURI,
    val isPreviewPlaying: Boolean = false,
    val previewPositionMs: Long = 0L,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportedVideoId: Long? = null,
    val statusMessage: String? = null
)

class FaceVoiceViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository: VideoRepository = VideoRepository(
        context = appContext,
        dao = AppDatabase.getInstance(appContext).videoProjectDao()
    )
    private val recorderManager = VoiceRecorderManager(appContext)

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val recordingState: StateFlow<RecordingLiveState> = recorderManager.state

    val savedVideos: StateFlow<List<VideoProjectEntity>> = repository.allVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val languageCode: StateFlow<String> = repository.languageCode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "bn")

    private var mediaPlayer: MediaPlayer? = null
    private var previewTickerJob: Job? = null
    private var exportJob: Job? = null
    private var mixJob: Job? = null

    init {
        loadSamplePortrait()
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            val next = if (languageCode.value == "bn") "en" else "bn"
            repository.setLanguageCode(next)
        }
    }

    fun selectPhotoUri(uri: Uri) {
        stopPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isDetectingFace = true, isAdjustingLandmarks = false) }
            try {
                val bmp = FaceLandmarkDetector.loadBitmapFromUri(appContext, uri)
                if (bmp == null) {
                    _uiState.update { it.copy(isDetectingFace = false) }
                    return@launch
                }
                val detected = runCatching { FaceLandmarkDetector.detectLandmarks(bmp) }
                    .getOrDefault(FaceLandmarksNormalized(isAutoDetected = false))
                _uiState.update {
                    it.copy(
                        photoBitmap = bmp,
                        landmarks = detected,
                        isDetectingFace = false
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isDetectingFace = false) }
            }
        }
    }

    fun loadSamplePortrait() {
        stopPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isDetectingFace = true, isAdjustingLandmarks = false) }
            try {
                val bmp = FaceLandmarkDetector.loadBitmapFromDrawable(appContext, R.drawable.img_kajol_portrait)
                if (bmp == null) {
                    _uiState.update { it.copy(isDetectingFace = false) }
                    return@launch
                }
                val detected = runCatching { FaceLandmarkDetector.detectLandmarks(bmp) }
                    .getOrDefault(FaceLandmarksNormalized(isAutoDetected = false))
                _uiState.update {
                    it.copy(
                        photoBitmap = bmp,
                        landmarks = detected,
                        isDetectingFace = false
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isDetectingFace = false) }
            }
        }
    }

    fun toggleAdjustLandmarks() {
        _uiState.update { it.copy(isAdjustingLandmarks = !it.isAdjustingLandmarks) }
    }

    fun updateMouthCenter(nx: Float, ny: Float) {
        _uiState.update { state ->
            val old = state.landmarks
            val dx = nx - old.mouthCenter.x
            val dy = ny - old.mouthCenter.y
            state.copy(
                landmarks = old.copy(
                    mouthCenter = NormPoint(nx.coerceIn(0.1f, 0.9f), ny.coerceIn(0.2f, 0.9f)),
                    mouthLeft = NormPoint((old.mouthLeft.x + dx).coerceIn(0.05f, 0.85f), (old.mouthLeft.y + dy).coerceIn(0.2f, 0.9f)),
                    mouthRight = NormPoint((old.mouthRight.x + dx).coerceIn(0.15f, 0.95f), (old.mouthRight.y + dy).coerceIn(0.2f, 0.9f)),
                    mouthBottom = NormPoint(nx.coerceIn(0.1f, 0.9f), (old.mouthBottom.y + dy).coerceIn(0.22f, 0.94f)),
                    isAutoDetected = true
                )
            )
        }
    }

    fun updateLeftEye(nx: Float, ny: Float) {
        _uiState.update { state ->
            state.copy(
                landmarks = state.landmarks.copy(
                    leftEye = NormPoint(nx.coerceIn(0.1f, 0.8f), ny.coerceIn(0.1f, 0.7f)),
                    isAutoDetected = true
                )
            )
        }
    }

    fun updateRightEye(nx: Float, ny: Float) {
        _uiState.update { state ->
            state.copy(
                landmarks = state.landmarks.copy(
                    rightEye = NormPoint(nx.coerceIn(0.2f, 0.9f), ny.coerceIn(0.1f, 0.7f)),
                    isAutoDetected = true
                )
            )
        }
    }

    fun selectVoiceMode(mode: VoiceSourceMode) {
        if (recordingState.value.isRecording) return
        _uiState.update { it.copy(voiceMode = mode) }
    }

    fun startRecording() {
        stopPlayback()
        recorderManager.startRecording(
            scope = viewModelScope,
            onFinished = { wavFile, durationMs ->
                viewModelScope.launch {
                    val envelope = WavAudioUtils.analyzeWavEnvelope(wavFile, fps = 30)
                    _uiState.update {
                        it.copy(
                            wavFile = wavFile,
                            audioDisplayName = "Mic Voice",
                            audioDurationMs = envelope.durationMs.coerceAtLeast(durationMs),
                            audioEnvelope = envelope,
                            wasAudioTrimmed = false,
                            timedCaptions = emptyList()
                        )
                    }
                    rebuildMixedAudio()
                }
            },
            onError = { msg ->
                _uiState.update { it.copy(statusMessage = msg) }
            }
        )
    }

    fun stopRecording() {
        recorderManager.stopRecording()
    }

    fun importAudioUri(uri: Uri, displayName: String) {
        stopPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isAudioBusy = true, wasAudioTrimmed = false) }
            val result = AudioImportDecoder.decodeUriToWav(appContext, uri)
            if (result != null) {
                val envelope = WavAudioUtils.analyzeWavEnvelope(result.wavFile, fps = 30)
                _uiState.update {
                    it.copy(
                        wavFile = result.wavFile,
                        audioDisplayName = displayName,
                        audioDurationMs = envelope.durationMs.coerceAtLeast(result.durationMs),
                        audioEnvelope = envelope,
                        wasAudioTrimmed = result.wasTrimmed,
                        isAudioBusy = false,
                        timedCaptions = emptyList()
                    )
                }
                rebuildMixedAudio()
            } else {
                _uiState.update { it.copy(isAudioBusy = false, statusMessage = "Could not decode audio file") }
            }
        }
    }

    fun updateTtsText(text: String) {
        _uiState.update { it.copy(ttsText = text) }
    }

    fun updateTtsLanguageOption(option: TtsLanguageOption) {
        _uiState.update { it.copy(ttsLanguageOption = option) }
    }

    fun updateTtsSpeechRate(rate: Float) {
        _uiState.update { it.copy(ttsSpeechRate = rate) }
    }

    fun updateSyncTtsAsCaptions(sync: Boolean) {
        _uiState.update { state ->
            val segments = if (sync && state.ttsText.isNotBlank() && state.audioDurationMs > 0L) {
                TtsVoiceGenerator.buildTimedCaptions(state.ttsText, state.audioDurationMs)
            } else {
                emptyList()
            }
            state.copy(syncTtsAsCaptions = sync, timedCaptions = segments)
        }
    }

    fun generateTtsVoice(errorFallback: String) {
        val text = _uiState.value.ttsText.trim()
        if (text.isEmpty()) return
        stopPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isAudioBusy = true, wasAudioTrimmed = false) }
            val result = TtsVoiceGenerator.synthesizeToWav(
                context = appContext,
                text = text,
                languageOption = _uiState.value.ttsLanguageOption,
                speechRate = _uiState.value.ttsSpeechRate
            )
            if (result != null) {
                val envelope = WavAudioUtils.analyzeWavEnvelope(result.wavFile, fps = 30)
                val finalDur = envelope.durationMs.coerceAtLeast(result.durationMs)
                val segments = if (_uiState.value.syncTtsAsCaptions) {
                    TtsVoiceGenerator.buildTimedCaptions(text, finalDur)
                } else {
                    emptyList()
                }
                _uiState.update {
                    it.copy(
                        wavFile = result.wavFile,
                        audioDisplayName = text.take(24),
                        audioDurationMs = finalDur,
                        audioEnvelope = envelope,
                        wasAudioTrimmed = result.wasTrimmed,
                        isAudioBusy = false,
                        timedCaptions = segments,
                        captionText = if (it.syncTtsAsCaptions) text.take(160) else it.captionText
                    )
                }
                rebuildMixedAudio()
            } else {
                _uiState.update { it.copy(isAudioBusy = false, statusMessage = errorFallback) }
            }
        }
    }

    fun selectMusicPreset(preset: BackgroundMusicPreset) {
        stopPlayback()
        _uiState.update { it.copy(musicPreset = preset) }
        rebuildMixedAudio()
    }

    fun importCustomMusicUri(uri: Uri, displayName: String) {
        stopPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isMixingMusic = true) }
            val result = AudioImportDecoder.decodeUriToWav(appContext, uri)
            if (result != null) {
                _uiState.update {
                    it.copy(
                        musicPreset = BackgroundMusicPreset.CUSTOM_FILE,
                        customMusicWavFile = result.wavFile,
                        customMusicName = displayName,
                        isMixingMusic = false
                    )
                }
                rebuildMixedAudio()
            } else {
                _uiState.update { it.copy(isMixingMusic = false, statusMessage = "Could not load music file") }
            }
        }
    }

    fun setMusicVolume(volume: Float) {
        _uiState.update { it.copy(musicVolume = volume) }
        rebuildMixedAudio()
    }

    private fun rebuildMixedAudio() {
        val state = _uiState.value
        val voice = state.wavFile ?: return
        if (!voice.exists()) return

        mixJob?.cancel()
        mixJob = viewModelScope.launch {
            if (state.musicPreset == BackgroundMusicPreset.NONE) {
                _uiState.update { it.copy(mixedWavFile = voice, isMixingMusic = false) }
                return@launch
            }
            _uiState.update { it.copy(isMixingMusic = true) }
            val mixed = AudioMixer.mixVoiceWithMusic(
                context = appContext,
                voiceWavFile = voice,
                musicPreset = state.musicPreset,
                customMusicWavFile = state.customMusicWavFile,
                musicVolume = state.musicVolume
            )
            _uiState.update { it.copy(mixedWavFile = mixed, isMixingMusic = false) }
        }
    }

    fun toggleAudioOnlyPlayback() {
        if (_uiState.value.isAudioPlaying) {
            stopPlayback()
        } else {
            startPlayback(withFacePreview = false)
        }
    }

    fun toggleTalkingPreview() {
        if (_uiState.value.isPreviewPlaying) {
            stopPlayback()
        } else {
            startPlayback(withFacePreview = true)
        }
    }

    private fun startPlayback(withFacePreview: Boolean) {
        val state = _uiState.value
        val file = (state.mixedWavFile ?: state.wavFile) ?: return
        if (!file.exists()) return
        stopPlayback()

        runCatching {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    stopPlayback()
                }
                start()
            }
            mediaPlayer = player
            _uiState.update {
                it.copy(
                    isAudioPlaying = !withFacePreview,
                    isPreviewPlaying = withFacePreview,
                    previewPositionMs = 0L
                )
            }
            if (withFacePreview) {
                previewTickerJob = viewModelScope.launch {
                    while (isActive && mediaPlayer?.isPlaying == true) {
                        val pos = runCatching { mediaPlayer?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
                        _uiState.update { it.copy(previewPositionMs = pos) }
                        delay(33L)
                    }
                }
            }
        }.onFailure {
            stopPlayback()
        }
    }

    fun stopPlayback() {
        previewTickerJob?.cancel()
        previewTickerJob = null
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.stop()
            }
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _uiState.update {
            it.copy(
                isAudioPlaying = false,
                isPreviewPlaying = false,
                previewPositionMs = 0L
            )
        }
    }

    fun setAspectRatio(ratio: VideoAspectRatio) {
        _uiState.update { it.copy(aspectRatio = ratio) }
    }

    fun setLipIntensity(value: Float) {
        _uiState.update { it.copy(lipIntensity = value) }
    }

    fun setEnableHeadMotion(enabled: Boolean) {
        _uiState.update { it.copy(enableHeadMotion = enabled) }
    }

    fun setShowWaveform(enabled: Boolean) {
        _uiState.update { it.copy(showWaveform = enabled) }
    }

    fun setCaptionText(text: String) {
        _uiState.update { state ->
            val segments = if (text.isBlank()) {
                emptyList()
            } else if (state.audioDurationMs > 0L && text.length > 36) {
                TtsVoiceGenerator.buildTimedCaptions(text, state.audioDurationMs)
            } else {
                emptyList()
            }
            state.copy(captionText = text, timedCaptions = segments)
        }
    }

    fun setCaptionFontStyle(style: CaptionFontStyle) {
        _uiState.update { it.copy(captionFontStyle = style) }
    }

    fun exportVideo(defaultTitle: String, successMsg: String) {
        val state = _uiState.value
        val bitmap = state.photoBitmap ?: return
        val voiceWav = state.wavFile ?: return
        val envelope = state.audioEnvelope ?: return
        if (state.isExporting) return

        stopPlayback()
        exportJob = viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, exportProgress = 0f, exportedVideoId = null) }
            runCatching {
                val finalAudioWav = if (state.musicPreset != BackgroundMusicPreset.NONE) {
                    AudioMixer.mixVoiceWithMusic(
                        context = appContext,
                        voiceWavFile = voiceWav,
                        musicPreset = state.musicPreset,
                        customMusicWavFile = state.customMusicWavFile,
                        musicVolume = state.musicVolume
                    )
                } else {
                    voiceWav
                }

                val captionTypeface = runCatching {
                    ResourcesCompat.getFont(appContext, state.captionFontStyle.fontResId)
                }.getOrNull()

                val mp4File = Mp4VideoExporter.exportMp4(
                    context = appContext,
                    sourceBitmap = bitmap,
                    landmarks = state.landmarks,
                    audioWavFile = finalAudioWav,
                    voiceEnvelope = envelope,
                    aspectRatio = state.aspectRatio,
                    lipIntensity = state.lipIntensity,
                    enableHeadMotion = state.enableHeadMotion,
                    showWaveform = state.showWaveform,
                    captionText = state.captionText,
                    timedCaptions = state.timedCaptions,
                    captionTypeface = captionTypeface,
                    onProgress = { prog ->
                        _uiState.update { it.copy(exportProgress = prog) }
                    }
                )
                val title = state.captionText.trim().take(32).ifEmpty {
                    state.audioDisplayName.trim().take(28).ifEmpty { defaultTitle }
                }
                val id = repository.saveVideoProject(
                    title = title,
                    videoFile = mp4File,
                    sourceBitmap = bitmap,
                    durationMs = envelope.durationMs,
                    aspectRatio = state.aspectRatio.labelKey
                )
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 1f,
                        exportedVideoId = id,
                        statusMessage = successMsg
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        statusMessage = err.message ?: "Export cancelled"
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { it.copy(isExporting = false, exportProgress = 0f) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun clearExportedNavigationTrigger() {
        _uiState.update { it.copy(exportedVideoId = null) }
    }

    suspend fun getVideoProject(id: Long): VideoProjectEntity? = repository.getVideoById(id)

    fun saveVideoToGallery(videoPath: String, okMsg: String, failMsg: String) {
        viewModelScope.launch {
            val saved = repository.saveVideoToDeviceGallery(videoPath)
            _uiState.update { it.copy(statusMessage = if (saved) okMsg else failMsg) }
        }
    }

    fun buildShareIntent(videoPath: String): Intent? = repository.buildShareIntent(videoPath)

    fun deleteVideoProject(project: VideoProjectEntity) {
        viewModelScope.launch {
            repository.deleteVideoProject(project)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopPlayback()
        recorderManager.release()
    }
}
