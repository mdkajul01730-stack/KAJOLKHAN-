package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.AudioEnvelope
import com.example.model.CaptionFontStyle
import com.example.model.FaceLandmarksNormalized
import com.example.model.TimedCaptionSegment
import com.example.model.VideoAspectRatio
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioEmeraldSoft
import com.example.ui.theme.StudioSky
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceBorder
import com.example.ui.theme.StudioSurfaceElevated
import com.example.video.FaceAnimatorRenderer
import kotlin.math.hypot
import kotlin.math.max

@Composable
fun PortraitStageCard(
    photoBitmap: Bitmap?,
    landmarks: FaceLandmarksNormalized,
    isDetectingFace: Boolean,
    isAdjustingLandmarks: Boolean,
    aspectRatio: VideoAspectRatio,
    isPreviewPlaying: Boolean,
    previewPositionMs: Long,
    audioEnvelope: AudioEnvelope?,
    lipIntensity: Float,
    enableHeadMotion: Boolean,
    animateMouth: Boolean,
    showWaveform: Boolean,
    captionText: String,
    timedCaptions: List<TimedCaptionSegment>,
    captionFontStyle: CaptionFontStyle,
    canPreview: Boolean,
    onTogglePreview: () -> Unit,
    onPickPhoto: () -> Unit,
    onTakeSelfie: () -> Unit,
    onUseDemoPhoto: () -> Unit,
    onToggleAdjustLandmarks: () -> Unit,
    onDragMouth: (Float, Float) -> Unit,
    onDragLeftEye: (Float, Float) -> Unit,
    onDragRightEye: (Float, Float) -> Unit,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.step_photo_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.step_photo_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (photoBitmap != null) {
                    Surface(
                        color = if (landmarks.isAutoDetected) StudioEmeraldSoft else StudioSurfaceElevated,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            1.dp,
                            if (landmarks.isAutoDetected) StudioEmerald.copy(alpha = 0.45f) else StudioAmber.copy(alpha = 0.5f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (landmarks.isAutoDetected) StudioEmerald else StudioAmber,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.badge_face_match),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (landmarks.isAutoDetected) StudioEmerald else StudioAmber
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Main Stage Area
            val stageRatio = when (aspectRatio) {
                VideoAspectRatio.PORTRAIT_9_16 -> 0.75f
                VideoAspectRatio.SQUARE_1_1 -> 1f
                VideoAspectRatio.LANDSCAPE_16_9 -> 1.45f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(stageRatio)
                    .clip(RoundedCornerShape(18.dp))
                    .background(StudioSurfaceElevated)
                    .border(
                        width = if (isPreviewPlaying) 2.dp else 1.dp,
                        color = if (isPreviewPlaying) StudioCoral else StudioSurfaceBorder,
                        shape = RoundedCornerShape(18.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (photoBitmap == null) {
                    EmptyPhotoPrompt()
                } else if (isPreviewPlaying && audioEnvelope != null) {
                    LiveTalkingPreviewCanvas(
                        photoBitmap = photoBitmap,
                        landmarks = landmarks,
                        aspectRatio = aspectRatio,
                        previewPositionMs = previewPositionMs,
                        audioEnvelope = audioEnvelope,
                        lipIntensity = lipIntensity,
                        enableHeadMotion = enableHeadMotion,
                        animateMouth = animateMouth,
                        showWaveform = showWaveform,
                        captionText = captionText,
                        timedCaptions = timedCaptions,
                        captionFontStyle = captionFontStyle
                    )
                } else {
                    StaticPortraitWithLandmarkOverlay(
                        photoBitmap = photoBitmap,
                        landmarks = landmarks,
                        isAdjustingLandmarks = isAdjustingLandmarks,
                        onDragMouth = onDragMouth,
                        onDragLeftEye = onDragLeftEye,
                        onDragRightEye = onDragRightEye
                    )
                }

                if (isPreviewPlaying) {
                    Surface(
                        color = StudioCoral.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.stage_live_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (photoBitmap != null && canPreview && !isAdjustingLandmarks) {
                    Surface(
                        onClick = onTogglePreview,
                        shape = RoundedCornerShape(50),
                        color = if (isPreviewPlaying) StudioAmber else StudioCoral,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .testTag("stage_preview_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (isPreviewPlaying) Color.Black else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPreviewPlaying) {
                                    stringResource(R.string.stage_stop_chip)
                                } else {
                                    stringResource(R.string.stage_preview_chip)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isPreviewPlaying) Color.Black else Color.White
                            )
                        }
                    }
                }

                if (isDetectingFace) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xAA0B0D14)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = StudioCoral, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.face_detecting),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            if (photoBitmap != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isAdjustingLandmarks) {
                            stringResource(R.string.hint_drag_markers)
                        } else if (landmarks.isAutoDetected) {
                            stringResource(R.string.face_detected_ok)
                        } else {
                            stringResource(R.string.face_not_detected)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (landmarks.isAutoDetected) StudioEmerald else StudioAmber,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onToggleAdjustLandmarks,
                        modifier = Modifier.testTag("adjust_landmarks_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isAdjustingLandmarks) StudioEmerald else StudioSurfaceBorder
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isAdjustingLandmarks) StudioEmerald else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAdjustingLandmarks) {
                                stringResource(R.string.btn_done_adjust)
                            } else {
                                stringResource(R.string.btn_adjust_landmarks)
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Photo Selection Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onPickPhoto,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp)
                        .testTag("pick_photo_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = StudioCoral,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_pick_photo),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onTakeSelfie,
                    modifier = Modifier
                        .weight(0.9f)
                        .height(48.dp)
                        .testTag("take_selfie_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StudioSurfaceBorder)
                ) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.btn_take_selfie),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onUseDemoPhoto,
                    modifier = Modifier
                        .weight(0.95f)
                        .height(48.dp)
                        .testTag("demo_photo_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StudioSurfaceBorder)
                ) {
                    Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(17.dp), tint = StudioAmber)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.btn_sample_photo),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyPhotoPrompt() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(id = R.drawable.img_studio_hero),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = 0.28f
        )
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(StudioCoral.copy(alpha = 0.25f), StudioAmber.copy(alpha = 0.25f)))
                    )
                    .border(1.dp, StudioCoral.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = StudioAmber,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.empty_photo_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.empty_photo_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun StaticPortraitWithLandmarkOverlay(
    photoBitmap: Bitmap,
    landmarks: FaceLandmarksNormalized,
    isAdjustingLandmarks: Boolean,
    onDragMouth: (Float, Float) -> Unit,
    onDragLeftEye: (Float, Float) -> Unit,
    onDragRightEye: (Float, Float) -> Unit
) {
    var activeTarget by remember { mutableStateOf(0) } // 1 = mouth, 2 = leftEye, 3 = rightEye

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val boxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val bmpW = photoBitmap.width.toFloat().coerceAtLeast(1f)
        val bmpH = photoBitmap.height.toFloat().coerceAtLeast(1f)
        val scale = minOf(boxW / bmpW, boxH / bmpH)
        val drawnW = bmpW * scale
        val drawnH = bmpH * scale
        val offsetX = (boxW - drawnW) * 0.5f
        val offsetY = (boxH - drawnH) * 0.5f

        Image(
            bitmap = photoBitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.step_photo_title),
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )

        val dragModifier = if (isAdjustingLandmarks) {
            Modifier.pointerInput(landmarks, boxW, boxH) {
                detectDragGestures(
                    onDragStart = { start ->
                        val mx = offsetX + landmarks.mouthCenter.x * drawnW
                        val my = offsetY + landmarks.mouthCenter.y * drawnH
                        val lex = offsetX + landmarks.leftEye.x * drawnW
                        val ley = offsetY + landmarks.leftEye.y * drawnH
                        val rex = offsetX + landmarks.rightEye.x * drawnW
                        val rey = offsetY + landmarks.rightEye.y * drawnH

                        val dMouth = hypot(start.x - mx, start.y - my)
                        val dLeft = hypot(start.x - lex, start.y - ley)
                        val dRight = hypot(start.x - rex, start.y - rey)

                        activeTarget = when (minOf(dMouth, dLeft, dRight)) {
                            dMouth -> 1
                            dLeft -> 2
                            else -> 3
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val nx = ((change.position.x - offsetX) / drawnW).coerceIn(0.05f, 0.95f)
                        val ny = ((change.position.y - offsetY) / drawnH).coerceIn(0.05f, 0.95f)
                        when (activeTarget) {
                            1 -> onDragMouth(nx, ny)
                            2 -> onDragLeftEye(nx, ny)
                            3 -> onDragRightEye(nx, ny)
                        }
                    }
                )
            }
        } else {
            Modifier
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(dragModifier)
        ) {
            if (isAdjustingLandmarks || landmarks.isAutoDetected) {
                val mx = offsetX + landmarks.mouthCenter.x * drawnW
                val my = offsetY + landmarks.mouthCenter.y * drawnH
                val lex = offsetX + landmarks.leftEye.x * drawnW
                val ley = offsetY + landmarks.leftEye.y * drawnH
                val rex = offsetX + landmarks.rightEye.x * drawnW
                val rey = offsetY + landmarks.rightEye.y * drawnH

                val alpha = if (isAdjustingLandmarks) 0.95f else 0.45f
                val mouthRadius = max(14f, (landmarks.mouthRight.x - landmarks.mouthLeft.x) * drawnW * 0.55f)

                drawCircle(
                    color = StudioEmerald.copy(alpha = alpha),
                    radius = mouthRadius,
                    center = Offset(mx, my),
                    style = Stroke(width = if (isAdjustingLandmarks) 4f else 2.2f)
                )
                drawCircle(
                    color = StudioSky.copy(alpha = alpha),
                    radius = if (isAdjustingLandmarks) 16f else 9f,
                    center = Offset(lex, ley),
                    style = Stroke(width = if (isAdjustingLandmarks) 3.5f else 2f)
                )
                drawCircle(
                    color = StudioSky.copy(alpha = alpha),
                    radius = if (isAdjustingLandmarks) 16f else 9f,
                    center = Offset(rex, rey),
                    style = Stroke(width = if (isAdjustingLandmarks) 3.5f else 2f)
                )
            }
        }
    }
}

@Composable
private fun LiveTalkingPreviewCanvas(
    photoBitmap: Bitmap,
    landmarks: FaceLandmarksNormalized,
    aspectRatio: VideoAspectRatio,
    previewPositionMs: Long,
    audioEnvelope: AudioEnvelope,
    lipIntensity: Float,
    enableHeadMotion: Boolean,
    animateMouth: Boolean,
    showWaveform: Boolean,
    captionText: String,
    timedCaptions: List<TimedCaptionSegment>,
    captionFontStyle: CaptionFontStyle
) {
    val context = LocalContext.current
    val captionTypeface = remember(captionFontStyle) {
        runCatching { ResourcesCompat.getFont(context, captionFontStyle.fontResId) }.getOrNull()
    }
    val previewWidth = when (aspectRatio) {
        VideoAspectRatio.PORTRAIT_9_16 -> 450
        VideoAspectRatio.SQUARE_1_1 -> 480
        VideoAspectRatio.LANDSCAPE_16_9 -> 640
    }
    val previewHeight = when (aspectRatio) {
        VideoAspectRatio.PORTRAIT_9_16 -> 800
        VideoAspectRatio.SQUARE_1_1 -> 480
        VideoAspectRatio.LANDSCAPE_16_9 -> 360
    }

    val renderer = remember(photoBitmap, landmarks, aspectRatio) {
        FaceAnimatorRenderer(
            sourceBitmap = photoBitmap,
            landmarks = landmarks,
            width = previewWidth,
            height = previewHeight
        )
    }

    val frameBitmap = remember(previewWidth, previewHeight) {
        Bitmap.createBitmap(previewWidth, previewHeight, Bitmap.Config.ARGB_8888)
    }

    DisposableEffect(renderer, frameBitmap) {
        onDispose {
            renderer.release()
            if (!frameBitmap.isRecycled) frameBitmap.recycle()
        }
    }

    val timeSec = previewPositionMs / 1000f
    val envIdx = ((timeSec * audioEnvelope.fps).toInt())
        .coerceIn(0, max(0, audioEnvelope.opennessFrames.size - 1))
    val openVal = if (audioEnvelope.opennessFrames.isNotEmpty()) audioEnvelope.opennessFrames[envIdx] else 0f
    val widthVal = if (audioEnvelope.widthModFrames.isNotEmpty()) audioEnvelope.widthModFrames[envIdx] else 0f

    val canvas = remember(frameBitmap) { Canvas(frameBitmap) }
    renderer.drawFrame(
        canvas = canvas,
        timeSec = timeSec,
        openness = openVal,
        widthMod = widthVal,
        lipIntensity = lipIntensity,
        enableHeadMotion = enableHeadMotion,
        animateMouth = animateMouth,
        showWaveform = showWaveform,
        captionText = captionText,
        timedCaptions = timedCaptions,
        captionTypeface = captionTypeface,
        waveformBars = audioEnvelope.waveformBars
    )

    Image(
        bitmap = frameBitmap.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Fit
    )
}
