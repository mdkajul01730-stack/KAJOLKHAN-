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
        private const val MESH_COLS = 28
        private const val MESH_ROWS = 28
    }

    val preparedBitmap: Bitmap
    private val mappedLeftEye: NormPoint
    private val mappedRightEye: NormPoint
    private val mappedNose: NormPoint
    private val mappedMouthLeft: NormPoint
    private val mappedMouthRight: NormPoint
    private val mappedMouthCenter: NormPoint
    private val mappedMouthBottom: NormPoint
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
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val captionBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(185, 11, 13, 20)
    }
    private val captionBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 255, 183, 77)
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
        val idealDy = (height * 0.44f) - targetCenterY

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
        showWaveform: Boolean,
        captionText: String,
        timedCaptions: List<TimedCaptionSegment>,
        captionTypeface: Typeface?,
        waveformBars: List<Float>
    ) {
        canvas.drawColor(Color.rgb(11, 13, 20))

        val effectiveOpen = (openness * lipIntensity).coerceIn(0f, 1.25f)
        val mouthCx = mappedMouthCenter.x * width
        val mouthCy = mappedMouthCenter.y * height
        val mouthHalfW = max(24f, abs(mappedMouthRight.x - mappedMouthLeft.x) * width * 0.56f)
        val noseY = mappedNose.y * height

        val maxDropPx = max(14f, mouthHalfW * 0.44f)
        val dropAmount = effectiveOpen * maxDropPx

        val influenceRx = mouthHalfW * 1.95f
        val influenceRyDown = mouthHalfW * 2.15f
        val influenceRyUp = max(12f, (mouthCy - noseY) * 0.72f)

        var i = 0
        while (i < baseVerts.size) {
            val bx = baseVerts[i]
            val by = baseVerts[i + 1]

            var vx = bx
            var vy = by

            val dxMouth = bx - mouthCx
            val dyMouth = by - mouthCy
            val nx = dxMouth / influenceRx
            val ny = if (dyMouth >= 0f) dyMouth / influenceRyDown else dyMouth / influenceRyUp
            val dist = hypot(nx, ny)

            if (dist < 1f && dropAmount > 0.25f) {
                val weight = 0.5f * (1f + cos(dist * PI.toFloat()))
                if (dyMouth >= -mouthHalfW * 0.10f) {
                    vy += dropAmount * weight
                } else {
                    vy -= dropAmount * 0.16f * weight
                }
                val horizWeight = weight * (1f - abs(nx).coerceIn(0f, 1f))
                vx += (nx * mouthHalfW * 0.10f) * widthMod * horizWeight
            }

            animVerts[i] = vx
            animVerts[i + 1] = vy
            i += 2
        }

        canvas.save()
        if (enableHeadMotion) {
            val swayDeg = sin(timeSec * 1.15f) * 0.85f + sin(timeSec * 2.4f) * 0.35f * effectiveOpen.coerceAtMost(1f)
            val bobY = sin(timeSec * 1.6f) * (height * 0.003f) - effectiveOpen * (height * 0.0035f)
            val scale = 1.022f + sin(timeSec * 1.1f) * 0.004f
            val pivotX = width * 0.5f
            val pivotY = height * 0.78f
            canvas.translate(0f, bobY)
            canvas.rotate(swayDeg, pivotX, pivotY)
            canvas.scale(scale, scale, pivotX, pivotY)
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

        if (dropAmount > 2.2f) {
            val openH = (dropAmount * 0.62f).coerceAtLeast(3f)
            val openW = mouthHalfW * (0.76f + widthMod * 0.08f)
            val cavityCy = mouthCy + dropAmount * 0.30f

            val cavityPath = Path().apply {
                moveTo(mouthCx - openW, cavityCy - openH * 0.12f)
                quadTo(mouthCx, cavityCy - openH * 0.62f, mouthCx + openW, cavityCy - openH * 0.12f)
                quadTo(mouthCx, cavityCy + openH * 1.05f, mouthCx - openW, cavityCy - openH * 0.12f)
                close()
            }

            oralPaint.shader = RadialGradient(
                mouthCx,
                cavityCy,
                max(openW, openH * 1.2f),
                intArrayOf(
                    Color.argb(235, 28, 10, 14),
                    Color.argb(200, 62, 24, 28),
                    Color.argb(0, 90, 42, 44)
                ),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.save()
            canvas.clipPath(cavityPath)
            canvas.drawOval(
                mouthCx - openW,
                cavityCy - openH * 0.75f,
                mouthCx + openW,
                cavityCy + openH * 1.05f,
                oralPaint
            )

            if (dropAmount > 5.5f) {
                teethPaint.color = Color.argb(
                    ((effectiveOpen.coerceAtMost(1f) * 115).toInt()).coerceIn(0, 115),
                    236,
                    228,
                    220
                )
                canvas.drawOval(
                    mouthCx - openW * 0.56f,
                    cavityCy - openH * 0.68f,
                    mouthCx + openW * 0.56f,
                    cavityCy - openH * 0.06f,
                    teethPaint
                )
            }
            canvas.restore()
        }

        if (enableHeadMotion) {
            val blinkPhase = timeSec % 3.8f
            val blinkAmount = when {
                blinkPhase in 2.60f..2.68f -> (blinkPhase - 2.60f) / 0.08f
                blinkPhase in 2.68f..2.77f -> 1f - ((blinkPhase - 2.68f) / 0.09f)
                else -> 0f
            }.coerceIn(0f, 1f)

            if (blinkAmount > 0.05f) {
                val eyeRadiusX = max(14f, abs(mappedRightEye.x - mappedLeftEye.x) * width * 0.16f)
                val eyeRadiusY = eyeRadiusX * 0.52f
                drawEyeBlink(canvas, mappedLeftEye.x * width, mappedLeftEye.y * height, eyeRadiusX, eyeRadiusY, blinkAmount)
                drawEyeBlink(canvas, mappedRightEye.x * width, mappedRightEye.y * height, eyeRadiusX, eyeRadiusY, blinkAmount)
            }
        }

        canvas.restore()

        val timeMs = (timeSec * 1000f).toLong()
        val activeSubtitle = if (timedCaptions.isNotEmpty()) {
            timedCaptions.firstOrNull { timeMs in it.startMs..it.endMs }?.text
                ?: timedCaptions.last().text
        } else {
            captionText.trim()
        }

        if (showWaveform || activeSubtitle.isNotBlank()) {
            val scrimTop = height * 0.70f
            scrimPaint.shader = LinearGradient(
                0f, scrimTop, 0f, height.toFloat(),
                Color.TRANSPARENT,
                Color.argb(200, 8, 10, 18),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, scrimTop, width.toFloat(), height.toFloat(), scrimPaint)
        }

        if (showWaveform && waveformBars.isNotEmpty()) {
            drawStudioWaveform(canvas, timeSec, effectiveOpen, waveformBars)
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
        val alpha = (235 * amount).toInt().coerceIn(0, 235)
        eyelidPaint.color = Color.argb(
            alpha,
            Color.red(eyelidColor),
            Color.green(eyelidColor),
            Color.blue(eyelidColor)
        )
        val topY = cy - ry * 1.1f
        val lidBottomY = cy - ry * 0.8f + (ry * 1.85f * amount)
        canvas.drawOval(cx - rx * 1.05f, topY, cx + rx * 1.05f, lidBottomY, eyelidPaint)

        lashPaint.color = Color.argb((190 * amount).toInt(), 28, 22, 24)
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
        captionTextPaint.textSize = (width * 0.038f).coerceIn(22f, 52f)
        captionTextPaint.setShadowLayer(4f, 0f, 2f, Color.argb(180, 0, 0, 0))

        val maxTextW = (width * 0.80f).toInt().coerceAtLeast(180)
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
