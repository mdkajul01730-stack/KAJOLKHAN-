package com.example.face

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.annotation.DrawableRes
import com.example.model.FaceLandmarksNormalized
import com.example.model.NormPoint
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

object FaceLandmarkDetector {

    private const val MAX_BITMAP_EDGE = 1920

    suspend fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return@runCatching null

            var sampleSize = 1
            while (max(srcW, srcH) / sampleSize > MAX_BITMAP_EDGE * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@runCatching null

            val rotationDeg = readExifRotation(context, uri)
            val oriented = if (rotationDeg != 0) {
                val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
                val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                if (rotated !== rawBitmap) rawBitmap.recycle()
                rotated
            } else {
                rawBitmap
            }
            scaleDownIfNeeded(oriented)
        }.getOrNull()
    }

    suspend fun loadBitmapFromDrawable(context: Context, @DrawableRes resId: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                val bmp = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return@runCatching null
                scaleDownIfNeeded(bmp)
            }.getOrNull()
        }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input: InputStream ->
                val exif = ExifInterface(input)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap): Bitmap {
        val maxEdge = max(bitmap.width, bitmap.height)
        if (maxEdge <= MAX_BITMAP_EDGE) return bitmap
        val ratio = MAX_BITMAP_EDGE.toFloat() / maxEdge.toFloat()
        val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    suspend fun detectLandmarks(bitmap: Bitmap): FaceLandmarksNormalized = withContext(Dispatchers.Default) {
        val faces: List<Face> = try {
            val options = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .setMinFaceSize(0.15f)
                .build()

            val detector = FaceDetection.getClient(options)
            val image = InputImage.fromBitmap(bitmap, 0)

            val result = suspendCancellableCoroutine<List<Face>> { cont ->
                detector.process(image)
                    .addOnSuccessListener { detected ->
                        if (cont.isActive) cont.resume(detected)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                cont.invokeOnCancellation {
                    runCatching { detector.close() }
                }
            }
            runCatching { detector.close() }
            result
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }

        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
            ?: return@withContext FaceLandmarksNormalized(isAutoDetected = false)

        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        fun norm(px: Float, py: Float) = NormPoint((px / w).coerceIn(0.02f, 0.98f), (py / h).coerceIn(0.02f, 0.98f))

        val box = face.boundingBox
        val leftEyeLm = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rightEyeLm = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val noseLm = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val mouthLeftLm = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
        val mouthRightLm = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
        val mouthBottomLm = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position

        val upperLipContour = face.getContour(FaceContour.UPPER_LIP_BOTTOM)?.points
        val lowerLipTopContour = face.getContour(FaceContour.LOWER_LIP_TOP)?.points
        val lowerLipBottomContour = face.getContour(FaceContour.LOWER_LIP_BOTTOM)?.points

        val leftEye = if (leftEyeLm != null) {
            norm(leftEyeLm.x, leftEyeLm.y)
        } else {
            norm(box.left + box.width() * 0.34f, box.top + box.height() * 0.38f)
        }

        val rightEye = if (rightEyeLm != null) {
            norm(rightEyeLm.x, rightEyeLm.y)
        } else {
            norm(box.left + box.width() * 0.66f, box.top + box.height() * 0.38f)
        }

        val noseBase = if (noseLm != null) {
            norm(noseLm.x, noseLm.y)
        } else {
            norm(box.exactCenterX(), box.top + box.height() * 0.56f)
        }

        val mouthLeft = if (!upperLipContour.isNullOrEmpty()) {
            val pt = upperLipContour.minByOrNull { it.x } ?: upperLipContour.first()
            norm(pt.x, pt.y)
        } else if (mouthLeftLm != null) {
            norm(mouthLeftLm.x, mouthLeftLm.y)
        } else {
            norm(box.left + box.width() * 0.36f, box.top + box.height() * 0.74f)
        }

        val mouthRight = if (!upperLipContour.isNullOrEmpty()) {
            val pt = upperLipContour.maxByOrNull { it.x } ?: upperLipContour.last()
            norm(pt.x, pt.y)
        } else if (mouthRightLm != null) {
            norm(mouthRightLm.x, mouthRightLm.y)
        } else {
            norm(box.left + box.width() * 0.64f, box.top + box.height() * 0.74f)
        }

        val mouthCenter = if (!upperLipContour.isNullOrEmpty() && !lowerLipTopContour.isNullOrEmpty()) {
            val avgX = (upperLipContour.map { it.x }.average() + lowerLipTopContour.map { it.x }.average()).toFloat() / 2f
            val avgY = (upperLipContour.map { it.y }.average() + lowerLipTopContour.map { it.y }.average()).toFloat() / 2f
            norm(avgX, avgY)
        } else {
            NormPoint((mouthLeft.x + mouthRight.x) / 2f, (mouthLeft.y + mouthRight.y) / 2f)
        }

        val mouthBottom = if (!lowerLipBottomContour.isNullOrEmpty()) {
            val pt = lowerLipBottomContour.maxByOrNull { it.y } ?: lowerLipBottomContour[lowerLipBottomContour.size / 2]
            norm(pt.x, pt.y)
        } else if (mouthBottomLm != null) {
            norm(mouthBottomLm.x, mouthBottomLm.y)
        } else {
            NormPoint(mouthCenter.x, (mouthCenter.y + box.height() / h * 0.06f).coerceIn(0.05f, 0.96f))
        }

        // Sample average skin color slightly above both eyes for natural eyelid blink overlay
        val eyelidColor = sampleSkinColor(
            bitmap = bitmap,
            px1 = (leftEye.x * w).toInt(),
            py1 = ((leftEye.y - (box.height() / h) * 0.055f) * h).toInt(),
            px2 = (rightEye.x * w).toInt(),
            py2 = ((rightEye.y - (box.height() / h) * 0.055f) * h).toInt()
        )

        val lipTint = sampleRegionColor(
            bitmap = bitmap,
            cx = (mouthCenter.x * w).toInt(),
            cy = (mouthBottom.y * h).toInt()
        )

        FaceLandmarksNormalized(
            leftEye = leftEye,
            rightEye = rightEye,
            noseBase = noseBase,
            mouthLeft = mouthLeft,
            mouthRight = mouthRight,
            mouthCenter = mouthCenter,
            mouthBottom = mouthBottom,
            faceCenterX = (box.exactCenterX() / w).coerceIn(0.1f, 0.9f),
            faceCenterY = (box.exactCenterY() / h).coerceIn(0.1f, 0.9f),
            faceWidth = (box.width() / w).coerceIn(0.18f, 0.92f),
            faceHeight = (box.height() / h).coerceIn(0.20f, 0.95f),
            eyelidColorArgb = eyelidColor,
            lipTintArgb = lipTint,
            isAutoDetected = true
        )
    }

    private fun sampleSkinColor(bitmap: Bitmap, px1: Int, py1: Int, px2: Int, py2: Int): Int {
        val c1 = sampleRegionColor(bitmap, px1, py1)
        val c2 = sampleRegionColor(bitmap, px2, py2)
        return Color.rgb(
            (Color.red(c1) + Color.red(c2)) / 2,
            (Color.green(c1) + Color.green(c2)) / 2,
            (Color.blue(c1) + Color.blue(c2)) / 2
        )
    }

    private fun sampleRegionColor(bitmap: Bitmap, cx: Int, cy: Int): Int {
        var r = 0
        var g = 0
        var b = 0
        var count = 0
        for (dx in -2..2) {
            for (dy in -2..2) {
                val x = (cx + dx).coerceIn(0, bitmap.width - 1)
                val y = (cy + dy).coerceIn(0, bitmap.height - 1)
                val pixel = bitmap.getPixel(x, y)
                r += Color.red(pixel)
                g += Color.green(pixel)
                b += Color.blue(pixel)
                count++
            }
        }
        return if (count > 0) Color.rgb(r / count, g / count, b / count) else Color.rgb(185, 140, 115)
    }
}
