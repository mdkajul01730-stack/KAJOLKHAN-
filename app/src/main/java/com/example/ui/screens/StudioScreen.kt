package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.audio.RecordingLiveState
import com.example.ui.components.PortraitStageCard
import com.example.ui.components.StyleAndExportCard
import com.example.ui.components.VoiceTrackCard
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.viewmodel.FaceVoiceViewModel
import com.example.viewmodel.StudioUiState
import java.io.File

@Composable
fun StudioScreen(
    uiState: StudioUiState,
    recordingState: RecordingLiveState,
    viewModel: FaceVoiceViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.selectPhotoUri(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.selectPhotoUri(uri)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = resolveFileName(context, uri) ?: "Audio"
            viewModel.importAudioUri(uri, name)
        }
    }

    val musicPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = resolveFileName(context, uri) ?: "Music"
            viewModel.importCustomMusicUri(uri, name)
        }
    }

    val ttsErrorText = stringResource(R.string.tts_error)
    val ttsBnMissingText = stringResource(R.string.tts_bn_missing_note)
    val defaultVideoTitle = stringResource(R.string.video_title_default)
    val exportSuccessText = stringResource(R.string.export_success)

    val canPreviewAndExport = uiState.photoBitmap != null &&
        uiState.wavFile != null &&
        uiState.audioEnvelope != null &&
        uiState.audioDurationMs > 0L &&
        !recordingState.isRecording &&
        !uiState.isAudioBusy &&
        !uiState.isMixingMusic

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .testTag("studio_lazy_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                StudioHeroBanner()
            }

            item {
                PortraitStageCard(
                    photoBitmap = uiState.photoBitmap,
                    landmarks = uiState.landmarks,
                    isDetectingFace = uiState.isDetectingFace,
                    isAdjustingLandmarks = uiState.isAdjustingLandmarks,
                    aspectRatio = uiState.aspectRatio,
                    isPreviewPlaying = uiState.isPreviewPlaying,
                    previewPositionMs = uiState.previewPositionMs,
                    audioEnvelope = uiState.audioEnvelope,
                    lipIntensity = uiState.lipIntensity,
                    enableHeadMotion = uiState.enableHeadMotion,
                    animateMouth = uiState.shouldAnimateMouth,
                    showWaveform = uiState.showWaveform,
                    captionText = uiState.captionText,
                    timedCaptions = uiState.timedCaptions,
                    captionFontStyle = uiState.captionFontStyle,
                    canPreview = canPreviewAndExport,
                    onTogglePreview = { viewModel.toggleTalkingPreview() },
                    onPickPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onTakeSelfie = {
                        val camFile = File(context.cacheDir, "selfie_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            camFile
                        )
                        pendingCameraUri = uri
                        takePictureLauncher.launch(uri)
                    },
                    onUseDemoPhoto = { viewModel.loadSamplePortrait() },
                    onToggleAdjustLandmarks = { viewModel.toggleAdjustLandmarks() },
                    onDragMouth = { x, y -> viewModel.updateMouthCenter(x, y) },
                    onDragLeftEye = { x, y -> viewModel.updateLeftEye(x, y) },
                    onDragRightEye = { x, y -> viewModel.updateRightEye(x, y) }
                )
            }

            item {
                VoiceTrackCard(
                    voiceMode = uiState.voiceMode,
                    recordingState = recordingState,
                    wavFile = uiState.wavFile,
                    audioDisplayName = uiState.audioDisplayName,
                    audioDurationMs = uiState.audioDurationMs,
                    audioEnvelope = uiState.audioEnvelope,
                    wasAudioTrimmed = uiState.wasAudioTrimmed,
                    isAudioBusy = uiState.isAudioBusy,
                    isMixingMusic = uiState.isMixingMusic,
                    isAudioPlaying = uiState.isAudioPlaying,
                    ttsText = uiState.ttsText,
                    ttsLanguageOption = uiState.ttsLanguageOption,
                    ttsVoiceStyle = uiState.ttsVoiceStyle,
                    ttsSpeechRate = uiState.ttsSpeechRate,
                    syncTtsAsCaptions = uiState.syncTtsAsCaptions,
                    musicTextContent = uiState.musicTextContent,
                    musicTextDurationSec = uiState.musicTextDurationSec,
                    musicPreset = uiState.musicPreset,
                    customMusicName = uiState.customMusicName,
                    musicVolume = uiState.musicVolume,
                    onSelectMode = { viewModel.selectVoiceMode(it) },
                    onStartRecord = { viewModel.startRecording() },
                    onStopRecord = { viewModel.stopRecording() },
                    onImportAudioClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                    onTtsTextChange = { viewModel.updateTtsText(it) },
                    onTtsLanguageChange = { viewModel.updateTtsLanguageOption(it) },
                    onTtsVoiceStyleChange = { viewModel.updateTtsVoiceStyle(it) },
                    onTtsSpeechRateChange = { viewModel.updateTtsSpeechRate(it) },
                    onSyncTtsCaptionsChange = { viewModel.updateSyncTtsAsCaptions(it) },
                    onGenerateTts = { viewModel.generateTtsVoice(ttsErrorText, ttsBnMissingText) },
                    onMusicTextChange = { viewModel.updateMusicTextContent(it) },
                    onMusicDurationChange = { viewModel.updateMusicTextDurationSec(it) },
                    onApplyMusicText = { viewModel.prepareMusicTextTrack() },
                    onSelectMusicPreset = { viewModel.selectMusicPreset(it) },
                    onPickMusicFileClick = { musicPickerLauncher.launch(arrayOf("audio/*")) },
                    onMusicVolumeChange = { viewModel.setMusicVolume(it) },
                    onToggleAudioPlayback = { viewModel.toggleAudioOnlyPlayback() }
                )
            }

            item {
                StyleAndExportCard(
                    aspectRatio = uiState.aspectRatio,
                    lipIntensity = uiState.lipIntensity,
                    enableHeadMotion = uiState.enableHeadMotion,
                    showWaveform = uiState.showWaveform,
                    captionText = uiState.captionText,
                    captionFontStyle = uiState.captionFontStyle,
                    canPreviewAndExport = canPreviewAndExport,
                    isPreviewPlaying = uiState.isPreviewPlaying,
                    isExporting = uiState.isExporting,
                    exportProgress = uiState.exportProgress,
                    onAspectRatioChange = { viewModel.setAspectRatio(it) },
                    onLipIntensityChange = { viewModel.setLipIntensity(it) },
                    onEnableHeadMotionChange = { viewModel.setEnableHeadMotion(it) },
                    onShowWaveformChange = { viewModel.setShowWaveform(it) },
                    onCaptionChange = { viewModel.setCaptionText(it) },
                    onCaptionFontStyleChange = { viewModel.setCaptionFontStyle(it) },
                    onTogglePreview = { viewModel.toggleTalkingPreview() },
                    onExportClick = { viewModel.exportVideo(defaultVideoTitle, exportSuccessText) },
                    onCancelExport = { viewModel.cancelExport() }
                )
            }
        }
    }
}

@Composable
private fun StudioHeroBanner() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(114.dp)
            .clip(RoundedCornerShape(20.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_studio_hero),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            StudioObsidian.copy(alpha = 0.88f),
                            StudioObsidian.copy(alpha = 0.55f),
                            StudioObsidian.copy(alpha = 0.72f)
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = StudioEmerald.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = stringResource(R.string.badge_face_match),
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = StudioCoral.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, StudioCoral.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = stringResource(R.string.badge_full_hd),
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioAmber,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
            }
        }
    }
}

private fun resolveFileName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()
}
