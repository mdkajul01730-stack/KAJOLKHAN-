package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.RecordingLiveState
import com.example.model.AudioEnvelope
import com.example.model.BackgroundMusicPreset
import com.example.model.TtsLanguageOption
import com.example.model.TtsVoiceStyle
import com.example.model.VoiceSourceMode
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralSoft
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceBorder
import com.example.ui.theme.StudioSurfaceElevated
import java.io.File

@Composable
fun VoiceTrackCard(
    voiceMode: VoiceSourceMode,
    recordingState: RecordingLiveState,
    wavFile: File?,
    audioDisplayName: String,
    audioDurationMs: Long,
    audioEnvelope: AudioEnvelope?,
    wasAudioTrimmed: Boolean,
    isAudioBusy: Boolean,
    isMixingMusic: Boolean,
    isAudioPlaying: Boolean,
    ttsText: String,
    ttsLanguageOption: TtsLanguageOption,
    ttsVoiceStyle: TtsVoiceStyle,
    ttsSpeechRate: Float,
    syncTtsAsCaptions: Boolean,
    musicTextContent: String,
    musicTextDurationSec: Int,
    musicPreset: BackgroundMusicPreset,
    customMusicName: String,
    musicVolume: Float,
    onSelectMode: (VoiceSourceMode) -> Unit,
    onStartRecord: () -> Unit,
    onStopRecord: () -> Unit,
    onImportAudioClick: () -> Unit,
    onTtsTextChange: (String) -> Unit,
    onTtsLanguageChange: (TtsLanguageOption) -> Unit,
    onTtsVoiceStyleChange: (TtsVoiceStyle) -> Unit,
    onTtsSpeechRateChange: (Float) -> Unit,
    onSyncTtsCaptionsChange: (Boolean) -> Unit,
    onGenerateTts: () -> Unit,
    onMusicTextChange: (String) -> Unit,
    onMusicDurationChange: (Int) -> Unit,
    onApplyMusicText: () -> Unit,
    onSelectMusicPreset: (BackgroundMusicPreset) -> Unit,
    onPickMusicFileClick: () -> Unit,
    onMusicVolumeChange: (Float) -> Unit,
    onToggleAudioPlayback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            onStartRecord()
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, StudioSurfaceBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.step_voice_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    color = StudioSurfaceElevated,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, StudioSurfaceBorder)
                ) {
                    Text(
                        text = stringResource(R.string.badge_max_duration),
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioAmber,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VoiceModeTab(
                    selected = voiceMode == VoiceSourceMode.RECORD,
                    label = stringResource(R.string.tab_record),
                    icon = Icons.Default.Mic,
                    onClick = { onSelectMode(VoiceSourceMode.RECORD) },
                    modifier = Modifier.testTag("tab_record")
                )
                VoiceModeTab(
                    selected = voiceMode == VoiceSourceMode.IMPORT,
                    label = stringResource(R.string.tab_import),
                    icon = Icons.Default.AudioFile,
                    onClick = { onSelectMode(VoiceSourceMode.IMPORT) },
                    modifier = Modifier.testTag("tab_import")
                )
                VoiceModeTab(
                    selected = voiceMode == VoiceSourceMode.TTS,
                    label = stringResource(R.string.tab_tts),
                    icon = Icons.Default.RecordVoiceOver,
                    onClick = { onSelectMode(VoiceSourceMode.TTS) },
                    modifier = Modifier.testTag("tab_tts")
                )
                VoiceModeTab(
                    selected = voiceMode == VoiceSourceMode.MUSIC_TEXT,
                    label = stringResource(R.string.tab_music_text),
                    icon = Icons.Default.MusicNote,
                    onClick = { onSelectMode(VoiceSourceMode.MUSIC_TEXT) },
                    modifier = Modifier.testTag("tab_music_text")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (voiceMode) {
                VoiceSourceMode.RECORD -> {
                    RecordMicSection(
                        hasMicPermission = hasMicPermission,
                        recordingState = recordingState,
                        onRequestPermissionAndRecord = {
                            if (hasMicPermission) {
                                onStartRecord()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onStopRecord = onStopRecord
                    )
                }

                VoiceSourceMode.IMPORT -> {
                    ImportAudioSection(
                        isBusy = isAudioBusy,
                        audioDisplayName = audioDisplayName,
                        audioDurationMs = audioDurationMs,
                        wasTrimmed = wasAudioTrimmed,
                        onPickAudio = onImportAudioClick
                    )
                }

                VoiceSourceMode.TTS -> {
                    TtsVoiceSection(
                        ttsText = ttsText,
                        ttsLanguageOption = ttsLanguageOption,
                        ttsVoiceStyle = ttsVoiceStyle,
                        ttsSpeechRate = ttsSpeechRate,
                        syncTtsAsCaptions = syncTtsAsCaptions,
                        isBusy = isAudioBusy,
                        onTextChange = onTtsTextChange,
                        onLanguageChange = onTtsLanguageChange,
                        onVoiceStyleChange = onTtsVoiceStyleChange,
                        onSpeechRateChange = onTtsSpeechRateChange,
                        onSyncCaptionsChange = onSyncTtsCaptionsChange,
                        onGenerate = onGenerateTts
                    )
                }

                VoiceSourceMode.MUSIC_TEXT -> {
                    MusicTextOnlySection(
                        musicTextContent = musicTextContent,
                        durationSec = musicTextDurationSec,
                        isBusy = isMixingMusic,
                        onTextChange = onMusicTextChange,
                        onDurationChange = onMusicDurationChange,
                        onApplyMusicText = onApplyMusicText
                    )
                }
            }

            if (wavFile != null && wavFile.exists() && audioDurationMs > 0L && !recordingState.isRecording) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, StudioSurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = StudioEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "$audioDisplayName (${formatDurationMs(audioDurationMs)})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = onToggleAudioPlayback,
                                enabled = !isMixingMusic,
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("play_audio_only_button"),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = StudioCoralSoft,
                                    contentColor = StudioCoral
                                )
                            ) {
                                Icon(
                                    imageVector = if (isAudioPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isAudioPlaying) {
                                        stringResource(R.string.btn_pause_audio)
                                    } else {
                                        stringResource(R.string.btn_play_audio)
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        if (audioEnvelope != null && audioEnvelope.waveformBars.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            WaveformBarsCanvas(
                                bars = audioEnvelope.waveformBars,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = StudioSurfaceBorder)
            Spacer(modifier = Modifier.height(14.dp))

            BackgroundMusicSection(
                musicPreset = musicPreset,
                customMusicName = customMusicName,
                musicVolume = musicVolume,
                isMixingMusic = isMixingMusic,
                onSelectPreset = onSelectMusicPreset,
                onPickMusicFile = onPickMusicFileClick,
                onVolumeChange = onMusicVolumeChange
            )
        }
    }
}

@Composable
private fun VoiceModeTab(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) StudioCoral else StudioSurfaceElevated,
        label = "tabBg"
    )
    Surface(
        onClick = onClick,
        modifier = modifier.height(46.dp),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, if (selected) StudioCoral else StudioSurfaceBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
