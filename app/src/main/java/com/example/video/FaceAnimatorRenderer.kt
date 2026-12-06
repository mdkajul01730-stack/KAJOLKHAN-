package com.example.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.model.FaceLandmarksNormalized
import com.example.model.NormPoint
import com.example.model.TimedCaptionSegment
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class FaceAnimatorRenderer(
    sourceBitmap: Bitmap,
    landmarks: FaceLandmarksNormalized,
    val width: Int,
    val height: Int
) {
    companion object {
        private const val MESH_COLS = 32
        private const val MESH_ROWS = 32
    }

    val preparedBitmap: Bitmap
    private val mappedLeftEye: NormPoint
    private val mappedRightEye: NormPoint
    private val mappedNose: NormPoint
    private val mappedMouthLeft: NormPoint
    private val mappedMouthRight: NormPoint
    private val mappedMouthCenter: NormPoint
    private val mappedMouthBottom: NormPoint
    private val mappedFaceCenterY: Float
    private val mappedFaceHeight: Float
    private val eyelidColor: Int

    private val baseVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)
    private val animVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val oralPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val teethPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyelidPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val captionBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(196, 10, 12, 20)
    }
    private val captionBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 255, 183, 77)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val captionTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    init {
        val srcW = sourceBitmap.width.toFloat().coerceAtLeast(1f)
        val srcH = sourceBitmap.height.toFloat().coerceAtLeast(1f)

        // Smart face-centered cover crop so the person's face is framed cleanly in Full HD
        val scale = max(width.toFloat() / srcW, height.toFloat() / srcH)
        val scaledW = srcW * scale
        val scaledH = srcH * scale

        val targetCenterX = landmarks.faceCenterX * scaledW
        val targetCenterY = landmarks.faceCenterY * scaledH
        val idealDx = (width * 0.5f) - targetCenterX
        val idealDy = (height * 0.43f) - targetCenterY

        val minDx = width - scaledW
        val minDy = height - scaledH
        val dx = idealDx.coerceIn(min(0f, minDx), max(0f, minDx))
        val dy = idealDy.coerceIn(min(0f, minDy), max(0f, minDy))

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(12, 14, 22))
        val dstRect = RectF(dx, dy, dx + scaledW, dy + scaledH)
        c.drawBitmap(sourceBitmap, null, dstRect, bitmapPaint)
        preparedBitmap = bmp

        fun mapPt(pt: NormPoint): NormPoint {
            val px = (dx + pt.x * scaledW) / width.toFloat()
            val py = (dy + pt.y * scaledH) / height.toFloat()
            return NormPoint(px.coerceIn(0.02f, 0.98f), py.coerceIn(0.02f, 0.98f))
        }

        mappedLeftEye = mapPt(landmarks.leftEye)
        mappedRightEye = mapPt(landmarks.rightEye)
        mappedNose = mapPt(landmarks.noseBase)
        mappedMouthLeft = mapPt(landmarks.mouthLeft)
        mappedMouthRight = mapPt(landmarks.mouthRight)
        mappedMouthCenter = mapPt(landmarks.mouthCenter)
        mappedMouthBottom = mapPt(landmarks.mouthBottom)
        mappedFaceCenterY = ((dy + landmarks.faceCenterY * scaledH) / height.toFloat()).coerceIn(0.15f, 0.85f)
        mappedFaceHeight = ((landmarks.faceHeight * scaledH) / height.toFloat()).coerceIn(0.20f, 0.90f)
        eyelidColor = landmarks.eyelidColorArgb

        var idx = 0
        for (row in 0..MESH_ROWS) {
            val vy = (row.toFloat() / MESH_ROWS) * height
            for (col in 0..MESH_COLS) {
                val vx = (col.toFloat() / MESH_COLS) * width
                baseVerts[idx++] = vx
                baseVerts[idx++] = vy
            }
        }
    }

    fun drawFrame(
        canvas: Canvas,
        timeSec: Float,
        openness: Float,
        widthMod: Float,
        lipIntensity: Float,
        enableHeadMotion: Boolean,
        animateMouth: Boolean = true,
        showWaveform: Boolean,
        captionText: String,
        timedCaptions: List<TimedCaptionSegment>,
        captionTypeface: Typeface?,
        waveformBars: List<Float>
    ) {
        canvas.drawColor(Color.rgb(10, 12, 19))

        val rawEnergy = openness.coerceIn(0f, 1.2f)
        val effectiveOpen = if (animateMouth) (rawEnergy * lipIntensity).coerceIn(0f, 1.35f) else 0f
        val mouthCx = mappedMouthCenter.x * width
        val mouthCy = mappedMouthCenter.y * height
        val mouthHalfW = max(28f, abs(mappedMouthRight.x - mappedMouthLeft.x) * width * 0.58f)
        val noseY = mappedNose.y * height

        val maxDropPx = max(24f, mouthHalfW * 0.72f)
        val dropAmount = effectiveOpen * maxDropPx

        val influenceRx = mouthHalfW * 2.35f
        val influenceRyDown = mouthHalfW * 2.70f
        val influenceRyUp = max(16f, (mouthCy - noseY) * 0.82f)

        val leftEyeX = mappedLeftEye.x * width
        val rightEyeX = mappedRightEye.x * width
        val browY = min(mappedLeftEye.y, mappedRightEye.y) * height - mouthHalfW * 0.45f
        val eyeSpan = max(40f, abs(rightEyeX - leftEyeX))
        val browLift = if (animateMouth) (effectiveOpen * mouthHalfW * 0.14f) else (sin(timeSec * 1.4f) * 3f)

        val breathPhase = sin(timeSec * 1.65f)
        val shoulderTopY = (mappedFaceCenterY + mappedFaceHeight * 0.36f) * height

        var i = 0
        while (i < baseVerts.size) {
            val bx = baseVerts[i]
            val by = baseVerts[i + 1]

            var vx = bx
            var vy = by

            // 1. Jaw, lips & cheek articulation when speaking
            if (animateMouth && dropAmount > 0.25f) {
                val dxMouth = bx - mouthCx
                val dyMouth = by - mouthCy
                val nx = dxMouth / influenceRx
                val ny = if (dyMouth >= 0f) dyMouth / influenceRyDown else dyMouth / influenceRyUp
                val dist = hypot(nx, ny)

                if (dist < 1f) {
                    val weight = 0.5f * (1f + cos(dist * PI.toFloat()))
                    if (dyMouth >= -mouthHalfW * 0.12f) {
                        vy += dropAmount * weight
                    } else {
                        vy -= dropAmount * 0.18f * weight
                    }
                    // Subtle cheek expansion & lip width modulation
                    val horizWeight = weight * (1f - abs(nx).coerceIn(0f, 1f))
                    vx += (nx * mouthHalfW * 0.16f) * widthMod * horizWeight
                }
            }

            // 2. Subtle eyebrow lift & micro-expression for lifelike face animation
            if (enableHeadMotion) {
                val browCx = (leftEyeX + rightEyeX) * 0.5f
                val dBrowX = (bx - browCx) / (eyeSpan * 1.15f)
                val dBrowY = (by - browY) / (eyeSpan * 0.55f)
                val dBrow = hypot(dBrowX, dBrowY)
                if (dBrow < 1f) {
                    val w = 0.5f * (1f + cos(dBrow * PI.toFloat()))
                    vy -= browLift * w
                }

                // 3. Natural breathing expansion in shoulders/chest
                if (by > shoulderTopY) {
                    val bodyWeight = ((by - shoulderTopY) / (height - shoulderTopY).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    vy -= breathPhase * (height * 0.0085f) * bodyWeight
                    vx += ((bx - width * 0.5f) / width) * breathPhase * (width * 0.012f) * bodyWeight
                }
            }

            animVerts[i] = vx
            animVerts[i + 1] = vy
            i += 2
        }

        canvas.save()
        if (enableHeadMotion) {
            val speakAccent = if (animateMouth) effectiveOpen.coerceAtMost(1f) else (rawEnergy * 0.65f)
            val swayDeg = sin(timeSec * 0.92f) * 2.15f + sin(timeSec * 2.2f) * 0.55f * speakAccent
            val panX = sin(timeSec * 0.62f) * (width * 0.016f)
            val bobY = sin(timeSec * 1.45f) * (height * 0.0085f) - speakAccent * (height * 0.0065f)
            val kenBurnsScale = 1.052f + sin(timeSec * 0.55f) * 0.026f + speakAccent * 0.008f
            val pivotX = width * 0.5f
            val pivotY = height * 0.72f
            canvas.translate(panX, bobY)
            canvas.rotate(swayDeg, pivotX, pivotY)
            canvas.scale(kenBurnsScale, kenBurnsScale, pivotX, pivotY)
        } else {
            // Even when head motion toggle is off, keep subtle cinematic 2% breathing so video feels alive
            val gentleScale = 1.018f + sin(timeSec * 0.7f) * 0.010f
            canvas.scale(gentleScale, gentleScale, width * 0.5f, height * 0.5f)
        }

        canvas.drawBitmapMesh(
            preparedBitmap,
            MESH_COLS,
            MESH_ROWS,
            animVerts,
            0,
            null,
            0,
            bitmapPaint
        )

        if (animateMouth && dropAmount > 2.0f) {
            val openH = (dropAmount * 0.64f).coerceAtLeast(3.5f)
            val openW = mouthHalfW * (0.78f + widthMod * 0.10f)
            val cavityCy = mouthCy + dropAmount * 0.30f

            val cavityPath = Path().apply {
                moveTo(mouthCx - openW, cavityCy - openH * 0.14f)
                quadTo(mouthCx, cavityCy - openH * 0.64f, mouthCx + openW, cavityCy - openH * 0.14f)
                quadTo(mouthCx, cavityCy + openH * 1.08f, mouthCx - openW, cavityCy - openH * 0.14f)
                close()
            }

            oralPaint.shader = RadialGradient(
                mouthCx,
                cavityCy,
                max(openW, openH * 1.25f),
                intArrayOf(
                    Color.argb(242, 24, 8, 12),
                    Color.argb(210, 58, 22, 26),
                    Color.argb(0, 90, 42, 44)
                ),
                floatArrayOf(0f, 0.74f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.save()
            canvas.clipPath(cavityPath)
            canvas.drawOval(
                mouthCx - openW,
                cavityCy - openH * 0.78f,
                mouthCx + openW,
                cavityCy + openH * 1.08f,
                oralPaint
            )

            if (dropAmount > 5.0f) {
                teethPaint.color = Color.argb(
                    ((effectiveOpen.coerceAtMost(1f) * 135).toInt()).coerceIn(0, 135),
                    240,
                    232,
                    224
                )
                canvas.drawOval(
                    mouthCx - openW * 0.58f,
                    cavityCy - openH * 0.68f,
                    mouthCx + openW * 0.58f,
                    cavityCy - openH * 0.04f,
                    teethPaint
                )
            }
            canvas.restore()
        }

        if (enableHeadMotion) {
            val blinkPhase = timeSec % 3.4f
            val blinkAmount = when {
                blinkPhase in 2.25f..2.33f -> (blinkPhase - 2.25f) / 0.08f
                blinkPhase in 2.33f..2.42f -> 1f - ((blinkPhase - 2.33f) / 0.09f)
                blinkPhase in 2.52f..2.59f -> (blinkPhase - 2.52f) / 0.07f
                blinkPhase in 2.59f..2.67f -> 1f - ((blinkPhase - 2.59f) / 0.08f)
                else -> 0f
            }.coerceIn(0f, 1f)

            if (blinkAmount > 0.05f) {
                val eyeRadiusX = max(14f, abs(mappedRightEye.x - mappedLeftEye.x) * width * 0.165f)
                val eyeRadiusY = eyeRadiusX * 0.54f
                drawEyeBlink(canvas, mappedLeftEye.x * width, mappedLeftEye.y * height, eyeRadiusX, eyeRadiusY, blinkAmount)
                drawEyeBlink(canvas, mappedRightEye.x * width, mappedRightEye.y * height, eyeRadiusX, eyeRadiusY, blinkAmount)
            }
        }

        canvas.restore()

        // Subtle reactive studio vignette so the frame feels polished and cinematic
        val pulseAlpha = (72 + (rawEnergy.coerceAtMost(1f) * 38)).toInt().coerceIn(50, 125)
        vignettePaint.shader = RadialGradient(
            width * 0.5f,
            height * 0.44f,
            max(width, height) * 0.72f,
            intArrayOf(Color.TRANSPARENT, Color.argb(pulseAlpha, 8, 10, 18)),
            floatArrayOf(0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vignettePaint)

        val timeMs = (timeSec * 1000f).toLong()
        val activeSubtitle = if (timedCaptions.isNotEmpty()) {
            timedCaptions.firstOrNull { timeMs in it.startMs..it.endMs }?.text
                ?: timedCaptions.last().text
        } else {
            captionText.trim()
        }

        if (showWaveform || activeSubtitle.isNotBlank()) {
            val scrimTop = height * 0.68f
            scrimPaint.shader = LinearGradient(
                0f, scrimTop, 0f, height.toFloat(),
                Color.TRANSPARENT,
                Color.argb(208, 8, 10, 18),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, scrimTop, width.toFloat(), height.toFloat(), scrimPaint)
        }

        if (showWaveform && waveformBars.isNotEmpty()) {
            drawStudioWaveform(canvas, timeSec, rawEnergy, waveformBars)
        }

        if (activeSubtitle.isNotBlank()) {
            drawCaptionPill(
                canvas = canvas,
                text = activeSubtitle,
                captionTypeface = captionTypeface,
                hasWaveformBelow = showWaveform
            )
        }
    }

    private fun drawEyeBlink(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        amount: Float
    ) {
        val alpha = (238 * amount).toInt().coerceIn(0, 238)
        eyelidPaint.color = Color.argb(
            alpha,
            Color.red(eyelidColor),
            Color.green(eyelidColor),
            Color.blue(eyelidColor)
        )
        val topY = cy - ry * 1.12f
        val lidBottomY = cy - ry * 0.8f + (ry * 1.88f * amount)
        canvas.drawOval(cx - rx * 1.06f, topY, cx + rx * 1.06f, lidBottomY, eyelidPaint)

        lashPaint.color = Color.argb((195 * amount).toInt(), 28, 22, 24)
        lashPaint.strokeWidth = max(2f, ry * 0.16f)
        val lashPath = Path().apply {
            moveTo(cx - rx, cy + ry * 0.08f * amount)
            quadTo(cx, lidBottomY + ry * 0.15f, cx + rx, cy + ry * 0.08f * amount)
        }
        canvas.drawPath(lashPath, lashPaint)
    }

    private fun drawStudioWaveform(
        canvas: Canvas,
        timeSec: Float,
        liveOpen: Float,
        bars: List<Float>
    ) {
        val count = min(34, bars.size)
        val areaW = width * 0.64f
        val startX = (width - areaW) * 0.5f
        val baseY = height * 0.94f
        val barSlot = areaW / count
        val barW = max(3f, barSlot * 0.56f)
        val maxBarH = height * 0.05f

        wavePaint.shader = LinearGradient(
            startX, baseY - maxBarH, startX + areaW, baseY,
            Color.rgb(255, 90, 95),
            Color.rgb(255, 183, 77),
            Shader.TileMode.CLAMP
        )

        for (i in 0 until count) {
            val phase = sin(timeSec * 9f + i * 0.55f) * 0.25f + 0.75f
            val amp = ((bars[i % bars.size] * 0.45f + liveOpen * 0.75f) * phase).coerceIn(0.12f, 1f)
            val bh = max(4f, maxBarH * amp)
            val left = startX + i * barSlot + (barSlot - barW) * 0.5f
            val rect = RectF(left, baseY - bh, left + barW, baseY)
            canvas.drawRoundRect(rect, barW * 0.5f, barW * 0.5f, wavePaint)
        }
    }

    private fun drawCaptionPill(
        canvas: Canvas,
        text: String,
        captionTypeface: Typeface?,
        hasWaveformBelow: Boolean
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return

        captionTextPaint.typeface = captionTypeface ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        captionTextPaint.textSize = (width * 0.040f).coerceIn(22f, 54f)
        captionTextPaint.setShadowLayer(4f, 0f, 2f, Color.argb(185, 0, 0, 0))

        val maxTextW = (width * 0.82f).toInt().coerceAtLeast(180)
        val layout = StaticLayout.Builder.obtain(clean, 0, clean.length, captionTextPaint, maxTextW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(3)
            .setLineSpacing(4f, 1.08f)
            .build()

        var maxLineW = 0f
        for (line in 0 until layout.lineCount) {
            maxLineW = max(maxLineW, layout.getLineWidth(line))
        }

        val boxW = max(120f, maxLineW) + width * 0.06f
        val boxH = layout.height.toFloat() + width * 0.036f
        val centerY = if (hasWaveformBelow) height * 0.835f else height * 0.89f
        val left = (width - boxW) * 0.5f
        val top = centerY - boxH * 0.5f
        val corner = width * 0.025f

        val pillRect = RectF(left, top, left + boxW, top + boxH)
        canvas.drawRoundRect(pillRect, corner, corner, captionBgPaint)
        canvas.drawRoundRect(pillRect, corner, corner, captionBorderPaint)

        canvas.save()
        canvas.translate((width - maxTextW) * 0.5f, top + (boxH - layout.height) * 0.5f)
        layout.draw(canvas)
        canvas.restore()
    }

    fun release() {
        if (!preparedBitmap.isRecycled) {
            preparedBitmap.recycle()
        }
    }
}
