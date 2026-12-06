package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.RecordingLiveState
import com.example.model.BackgroundMusicPreset
import com.example.model.TtsLanguageOption
import com.example.model.TtsVoiceStyle
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberSoft
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralSoft
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceBorder
import com.example.ui.theme.StudioSurfaceElevated
import java.util.Locale

@Composable
fun RecordMicSection(
    hasMicPermission: Boolean,
    recordingState: RecordingLiveState,
    onRequestPermissionAndRecord: () -> Unit,
    onStopRecord: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (recordingState.isRecording) 1.14f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "micScale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurfaceElevated)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "${formatDurationMs(recordingState.elapsedMs)} / 01:00",
            style = MaterialTheme.typography.headlineMedium,
            color = if (recordingState.isRecording) StudioCoral else MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { (recordingState.elapsedMs / 60_000f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = StudioCoral,
            trackColor = StudioSurfaceBorder
        )

        if (recordingState.isRecording && recordingState.liveBars.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            WaveformBarsCanvas(
                bars = recordingState.liveBars,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (!hasMicPermission && !recordingState.isRecording) {
            Text(
                text = stringResource(R.string.mic_permission_needed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        Button(
            onClick = {
                if (recordingState.isRecording) onStopRecord() else onRequestPermissionAndRecord()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .scale(if (recordingState.isRecording) pulseScale else 1f)
                .testTag("record_toggle_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (recordingState.isRecording) StudioAmber else StudioCoral,
                contentColor = if (recordingState.isRecording) Color.Black else Color.White
            )
        ) {
            Icon(
                imageVector = if (recordingState.isRecording) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (recordingState.isRecording) {
                    stringResource(R.string.btn_stop_record)
                } else if (!hasMicPermission) {
                    stringResource(R.string.btn_grant_mic)
                } else {
                    stringResource(R.string.btn_start_record)
                },
                style = MaterialTheme.typography.labelLarge
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.max_60s_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ImportAudioSection(
    isBusy: Boolean,
    audioDisplayName: String,
    audioDurationMs: Long,
    wasTrimmed: Boolean,
    onPickAudio: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurfaceElevated)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isBusy) {
            CircularProgressIndicator(color = StudioAmber, modifier = Modifier.size(30.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.audio_decoding),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            OutlinedButton(
                onClick = onPickAudio,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("pick_audio_button"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.6f))
            ) {
                Icon(Icons.Default.AudioFile, contentDescription = null, tint = StudioAmber)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.btn_pick_audio),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (audioDisplayName.isNotEmpty() && audioDurationMs > 0L) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.audio_imported_fmt, audioDisplayName, formatDurationMs(audioDurationMs)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioEmerald
                )
            }
            if (wasTrimmed) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.audio_trimmed_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioAmber
                )
            }
        }
    }
}

@Composable
fun TtsVoiceSection(
    ttsText: String,
    ttsLanguageOption: TtsLanguageOption,
    ttsVoiceStyle: TtsVoiceStyle,
    ttsSpeechRate: Float,
    syncTtsAsCaptions: Boolean,
    isBusy: Boolean,
    onTextChange: (String) -> Unit,
    onLanguageChange: (TtsLanguageOption) -> Unit,
    onVoiceStyleChange: (TtsVoiceStyle) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSyncCaptionsChange: (Boolean) -> Unit,
    onGenerate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurfaceElevated)
            .padding(14.dp)
    ) {
        Text(
            text = stringResource(R.string.tts_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = ttsText,
            onValueChange = { if (it.length <= 1200) onTextChange(it) },
            placeholder = {
                Text(
                    text = stringResource(R.string.tts_placeholder),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tts_text_input"),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = StudioCoral,
                unfocusedBorderColor = StudioSurfaceBorder,
                focusedContainerColor = StudioSurface,
                unfocusedContainerColor = StudioSurface
            )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.tts_script_smart_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = StudioEmerald
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = ttsLanguageOption == TtsLanguageOption.AUTO,
                onClick = { onLanguageChange(TtsLanguageOption.AUTO) },
                label = { Text(stringResource(R.string.tts_lang_auto)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = StudioCoralSoft,
                    selectedLabelColor = StudioCoral
                )
            )
            FilterChip(
                selected = ttsLanguageOption == TtsLanguageOption.BENGALI,
                onClick = { onLanguageChange(TtsLanguageOption.BENGALI) },
                label = { Text(stringResource(R.string.tts_lang_bn)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = StudioCoralSoft,
                    selectedLabelColor = StudioCoral
                )
            )
            FilterChip(
                selected = ttsLanguageOption == TtsLanguageOption.ENGLISH,
                onClick = { onLanguageChange(TtsLanguageOption.ENGLISH) },
                label = { Text(stringResource(R.string.tts_lang_en)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = StudioCoralSoft,
                    selectedLabelColor = StudioCoral
                )
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.voice_style_label),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TtsVoiceStyle.entries.forEach { style ->
                val selected = ttsVoiceStyle == style
                FilterChip(
                    selected = selected,
                    onClick = { onVoiceStyleChange(style) },
                    label = { Text(stringResource(style.labelResId)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioAmberSoft,
                        selectedLabelColor = StudioAmber
                    ),
                    modifier = Modifier.testTag("voice_style_${style.name.lowercase()}")
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.tts_auto_caption_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = syncTtsAsCaptions,
                onCheckedChange = onSyncCaptionsChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = StudioEmerald
                )
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.tts_speed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = String.format(Locale.US, "%.2fx", ttsSpeechRate),
                style = MaterialTheme.typography.labelMedium,
                color = StudioAmber
            )
        }
        Slider(
            value = ttsSpeechRate,
            onValueChange = onSpeechRateChange,
            valueRange = 0.7f..1.35f,
            colors = SliderDefaults.colors(thumbColor = StudioAmber, activeTrackColor = StudioAmber)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Button(
            onClick = onGenerate,
            enabled = !isBusy && ttsText.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("generate_tts_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioCoral, contentColor = Color.White)
        ) {
            if (isBusy) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.tts_generating))
            } else {
                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.btn_generate_tts))
            }
        }
    }
}

@Composable
fun MusicTextOnlySection(
    musicTextContent: String,
    durationSec: Int,
    isBusy: Boolean,
    onTextChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onApplyMusicText: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurfaceElevated)
            .padding(14.dp)
    ) {
        Text(
            text = stringResource(R.string.music_text_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = musicTextContent,
            onValueChange = { if (it.length <= 800) onTextChange(it) },
            placeholder = {
                Text(
                    text = stringResource(R.string.music_text_placeholder),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("music_text_input"),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = StudioAmber,
                unfocusedBorderColor = StudioSurfaceBorder,
                focusedContainerColor = StudioSurface,
                unfocusedContainerColor = StudioSurface
            )
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.music_text_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = StudioEmerald
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.music_text_duration),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(15, 30, 45, 60).forEach { sec ->
                val selected = durationSec == sec
                FilterChip(
                    selected = selected,
                    onClick = { onDurationChange(sec) },
                    label = { Text("${sec}s") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioAmberSoft,
                        selectedLabelColor = StudioAmber
                    ),
                    modifier = Modifier.testTag("music_duration_${sec}s")
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onApplyMusicText,
            enabled = !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("apply_music_text_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioAmber, contentColor = Color.Black)
        ) {
            if (isBusy) {
                CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.btn_apply_music_text))
            }
        }
    }
}

@Composable
fun BackgroundMusicSection(
    musicPreset: BackgroundMusicPreset,
    customMusicName: String,
    musicVolume: Float,
    isMixingMusic: Boolean,
    onSelectPreset: (BackgroundMusicPreset) -> Unit,
    onPickMusicFile: () -> Unit,
    onVolumeChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = StudioAmber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.music_section_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (isMixingMusic) {
                CircularProgressIndicator(color = StudioAmber, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BackgroundMusicPreset.entries.forEach { preset ->
                val selected = musicPreset == preset
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (preset == BackgroundMusicPreset.CUSTOM_FILE) {
                            onPickMusicFile()
                        } else {
                            onSelectPreset(preset)
                        }
                    },
                    label = {
                        Text(
                            text = stringResource(preset.labelResId),
                            maxLines = 1
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioAmberSoft,
                        selectedLabelColor = StudioAmber,
                        containerColor = StudioSurfaceElevated,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = StudioSurfaceBorder,
                        selectedBorderColor = StudioAmber
                    ),
                    modifier = Modifier.testTag("music_preset_${preset.name.lowercase()}")
                )
            }
        }

        if (musicPreset == BackgroundMusicPreset.CUSTOM_FILE && customMusicName.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.music_loaded_fmt, customMusicName),
                style = MaterialTheme.typography.bodyMedium,
                color = StudioEmerald,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (musicPreset != BackgroundMusicPreset.NONE) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.music_volume_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${(musicVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioAmber
                )
            }
            Slider(
                value = musicVolume,
                onValueChange = onVolumeChange,
                valueRange = 0.08f..0.85f,
                colors = SliderDefaults.colors(
                    thumbColor = StudioAmber,
                    activeTrackColor = StudioAmber
                )
            )
        }
    }
}

@Composable
fun WaveformBarsCanvas(
    bars: List<Float>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (bars.isEmpty()) return@Canvas
        val count = bars.size
        val slotW = size.width / count
        val barW = (slotW * 0.56f).coerceAtLeast(3f)
        val brush = Brush.horizontalGradient(listOf(StudioCoral, StudioAmber, StudioEmerald))

        for (i in 0 until count) {
            val amp = bars[i].coerceIn(0.08f, 1f)
            val bh = size.height * amp
            val x = i * slotW + (slotW - barW) * 0.5f
            val y = (size.height - bh) * 0.5f
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, y),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
            )
        }
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
