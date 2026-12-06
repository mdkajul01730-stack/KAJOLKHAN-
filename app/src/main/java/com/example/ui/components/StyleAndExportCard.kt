package com.example.ui.components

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
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CaptionFontStyle
import com.example.model.VideoAspectRatio
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralSoft
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioEmeraldSoft
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceBorder
import com.example.ui.theme.StudioSurfaceElevated
import java.util.Locale

@Composable
fun StyleAndExportCard(
    aspectRatio: VideoAspectRatio,
    lipIntensity: Float,
    enableHeadMotion: Boolean,
    showWaveform: Boolean,
    captionText: String,
    captionFontStyle: CaptionFontStyle,
    canPreviewAndExport: Boolean,
    isPreviewPlaying: Boolean,
    isExporting: Boolean,
    exportProgress: Float,
    onAspectRatioChange: (VideoAspectRatio) -> Unit,
    onLipIntensityChange: (Float) -> Unit,
    onEnableHeadMotionChange: (Boolean) -> Unit,
    onShowWaveformChange: (Boolean) -> Unit,
    onCaptionChange: (String) -> Unit,
    onCaptionFontStyleChange: (CaptionFontStyle) -> Unit,
    onTogglePreview: () -> Unit,
    onExportClick: () -> Unit,
    onCancelExport: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                    text = stringResource(R.string.step_style_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    color = StudioEmeraldSoft,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.HighQuality,
                            contentDescription = null,
                            tint = StudioEmerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.badge_full_hd),
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioEmerald
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RatioChip(
                    selected = aspectRatio == VideoAspectRatio.PORTRAIT_9_16,
                    label = stringResource(R.string.ratio_portrait),
                    onClick = { onAspectRatioChange(VideoAspectRatio.PORTRAIT_9_16) },
                    modifier = Modifier.weight(1f).testTag("ratio_9_16")
                )
                RatioChip(
                    selected = aspectRatio == VideoAspectRatio.SQUARE_1_1,
                    label = stringResource(R.string.ratio_square),
                    onClick = { onAspectRatioChange(VideoAspectRatio.SQUARE_1_1) },
                    modifier = Modifier.weight(1f).testTag("ratio_1_1")
                )
                RatioChip(
                    selected = aspectRatio == VideoAspectRatio.LANDSCAPE_16_9,
                    label = stringResource(R.string.ratio_landscape),
                    onClick = { onAspectRatioChange(VideoAspectRatio.LANDSCAPE_16_9) },
                    modifier = Modifier.weight(1f).testTag("ratio_16_9")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.label_lip_strength),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = String.format(Locale.US, "%d%%", (lipIntensity * 100).toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioAmber
                )
            }
            Slider(
                value = lipIntensity,
                onValueChange = onLipIntensityChange,
                valueRange = 0.6f..1.4f,
                colors = SliderDefaults.colors(
                    thumbColor = StudioCoral,
                    activeTrackColor = StudioCoral
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.toggle_head_motion),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = enableHeadMotion,
                    onCheckedChange = onEnableHeadMotionChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = StudioEmerald
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.toggle_waveform),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = showWaveform,
                    onCheckedChange = onShowWaveformChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = StudioCoral
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = captionText,
                onValueChange = { if (it.length <= 240) onCaptionChange(it) },
                label = { Text(stringResource(R.string.label_caption)) },
                placeholder = { Text(stringResource(R.string.placeholder_caption)) },
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("caption_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = StudioCoral,
                    unfocusedBorderColor = StudioSurfaceBorder,
                    focusedContainerColor = StudioSurfaceElevated,
                    unfocusedContainerColor = StudioSurfaceElevated
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.label_caption_font),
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
                CaptionFontStyle.entries.forEach { fontStyle ->
                    val selected = captionFontStyle == fontStyle
                    FilterChip(
                        selected = selected,
                        onClick = { onCaptionFontStyleChange(fontStyle) },
                        label = {
                            Text(
                                text = stringResource(fontStyle.labelResId),
                                fontFamily = FontFamily(Font(fontStyle.fontResId)),
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioCoralSoft,
                            selectedLabelColor = StudioCoral,
                            containerColor = StudioSurfaceElevated,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = StudioSurfaceBorder,
                            selectedBorderColor = StudioCoral
                        ),
                        modifier = Modifier.testTag("font_style_${fontStyle.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isExporting) {
                val pct = (exportProgress * 100).toInt().coerceIn(0, 100)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.exporting_fmt, pct),
                            style = MaterialTheme.typography.labelLarge,
                            color = StudioAmber
                        )
                        OutlinedButton(
                            onClick = onCancelExport,
                            modifier = Modifier.height(36.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(stringResource(R.string.btn_cancel_export))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { exportProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = StudioEmerald,
                        trackColor = StudioSurfaceBorder
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onTogglePreview,
                    enabled = canPreviewAndExport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("preview_talking_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isPreviewPlaying) StudioAmber else StudioSurfaceBorder
                    )
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Default.StopCircle else Icons.Default.PlayCircle,
                        contentDescription = null,
                        tint = if (isPreviewPlaying) StudioAmber else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isPreviewPlaying) {
                            stringResource(R.string.btn_stop_preview)
                        } else {
                            stringResource(R.string.btn_preview_talking)
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = onExportClick,
                    enabled = canPreviewAndExport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("export_mp4_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioCoral,
                        contentColor = Color.White,
                        disabledContainerColor = StudioSurfaceElevated,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_export_mp4),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun RatioChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier.height(44.dp),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = StudioCoralSoft,
            selectedLabelColor = StudioCoral,
            containerColor = StudioSurfaceElevated,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = StudioSurfaceBorder,
            selectedBorderColor = StudioCoral
        )
    )
}
