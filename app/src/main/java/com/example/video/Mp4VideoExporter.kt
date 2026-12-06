package com.example.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import com.example.audio.WavAudioUtils
import com.example.model.AudioEnvelope
import com.example.model.FaceLandmarksNormalized
import com.example.model.TimedCaptionSegment
import com.example.model.VideoAspectRatio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

object Mp4VideoExporter {

    private const val EXPORT_FPS = 30
    private const val TIMEOUT_US = 10_000L

    suspend fun exportMp4(
        context: Context,
        sourceBitmap: Bitmap,
        landmarks: FaceLandmarksNormalized,
        audioWavFile: File,
        voiceEnvelope: AudioEnvelope,
        aspectRatio: VideoAspectRatio,
        lipIntensity: Float,
        enableHeadMotion: Boolean,
        animateMouth: Boolean = true,
        showWaveform: Boolean,
        captionText: String,
        timedCaptions: List<TimedCaptionSegment>,
        captionTypeface: Typeface?,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.Default) {
        val fullHdW = aspectRatio.widthPx
        val fullHdH = aspectRatio.heightPx

        try {
            encodeInternal(
                context = context,
                sourceBitmap = sourceBitmap,
                landmarks = landmarks,
                audioWavFile = audioWavFile,
                voiceEnvelope = voiceEnvelope,
                width = fullHdW,
                height = fullHdH,
                bitrate = 8_000_000,
                lipIntensity = lipIntensity,
                enableHeadMotion = enableHeadMotion,
                animateMouth = animateMouth,
                showWaveform = showWaveform,
                captionText = captionText,
                timedCaptions = timedCaptions,
                captionTypeface = captionTypeface,
                onProgress = onProgress
            )
        } catch (t: Throwable) {
            if (t is InterruptedException) throw t
            // Fallback to 720p only if device AVC encoder rejects 1080p surface dimensions
            val fallbackW = (fullHdW * 2) / 3
            val fallbackH = (fullHdH * 2) / 3
            encodeInternal(
                context = context,
                sourceBitmap = sourceBitmap,
                landmarks = landmarks,
                audioWavFile = audioWavFile,
                voiceEnvelope = voiceEnvelope,
                width = fallbackW,
                height = fallbackH,
                bitrate = 4_200_000,
                lipIntensity = lipIntensity,
                enableHeadMotion = enableHeadMotion,
                animateMouth = animateMouth,
                showWaveform = showWaveform,
                captionText = captionText,
                timedCaptions = timedCaptions,
                captionTypeface = captionTypeface,
                onProgress = onProgress
            )
        }
    }

    private suspend fun encodeInternal(
        context: Context,
        sourceBitmap: Bitmap,
        landmarks: FaceLandmarksNormalized,
        audioWavFile: File,
        voiceEnvelope: AudioEnvelope,
        width: Int,
        height: Int,
        bitrate: Int,
        lipIntensity: Float,
        enableHeadMotion: Boolean,
        animateMouth: Boolean,
        showWaveform: Boolean,
        captionText: String,
        timedCaptions: List<TimedCaptionSegment>,
        captionTypeface: Typeface?,
        onProgress: (Float) -> Unit
    ): File {
        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val outputFile = File(exportDir, "facevoice_${System.currentTimeMillis()}.mp4")
        val tempFile = File(exportDir, "tmp_${System.currentTimeMillis()}.mp4")

        val (sampleRate, pcmSamples) = WavAudioUtils.readWavPcmSamples(audioWavFile)
        val maxSamples = ((WavAudioUtils.MAX_DURATION_MS * sampleRate) / 1000L).toInt()
        val clippedSamples = if (pcmSamples.size > maxSamples) pcmSamples.copyOf(maxSamples) else pcmSamples
        val durationMs = max(500L, (clippedSamples.size.toLong() * 1000L) / sampleRate)
        val totalFrames = max(15, ((durationMs * EXPORT_FPS) / 1000L).toInt())

        val renderer = FaceAnimatorRenderer(
            sourceBitmap = sourceBitmap,
            landmarks = landmarks,
            width = width,
            height = height
        )

        var videoEncoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, EXPORT_FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()

            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            audioEncoder.start()

            val mediaMuxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mediaMuxer

            var videoTrackIdx = -1
            var audioTrackIdx = -1
            var videoDone = false
            var audioDone = false
            var audioEosSent = false
            var videoEosSent = false
            var frameIndex = 0
            var pcmSampleCursor = 0

            val videoInfo = MediaCodec.BufferInfo()
            val audioInfo = MediaCodec.BufferInfo()

            val bufferedVideoSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
            val bufferedAudioSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()

            fun tryStartMuxer() {
                if (!muxerStarted && videoTrackIdx >= 0 && audioTrackIdx >= 0) {
                    mediaMuxer.start()
                    muxerStarted = true
                    for ((bytes, info) in bufferedVideoSamples) {
                        mediaMuxer.writeSampleData(videoTrackIdx, ByteBuffer.wrap(bytes), info)
                    }
                    bufferedVideoSamples.clear()
                    for ((bytes, info) in bufferedAudioSamples) {
                        mediaMuxer.writeSampleData(audioTrackIdx, ByteBuffer.wrap(bytes), info)
                    }
                    bufferedAudioSamples.clear()
                }
            }

            while (!videoDone || !audioDone) {
                if (!coroutineContext.isActive) {
                    throw InterruptedException("Export cancelled")
                }

                if (frameIndex < totalFrames) {
                    val timeSec = frameIndex.toFloat() / EXPORT_FPS.toFloat()
                    val envIdx = ((timeSec * voiceEnvelope.fps).toInt())
                        .coerceIn(0, max(0, voiceEnvelope.opennessFrames.size - 1))
                    val openVal = if (voiceEnvelope.opennessFrames.isNotEmpty()) voiceEnvelope.opennessFrames[envIdx] else 0f
                    val widthVal = if (voiceEnvelope.widthModFrames.isNotEmpty()) voiceEnvelope.widthModFrames[envIdx] else 0f

                    val canvas = inputSurface.lockCanvas(null)
                    try {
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
                            waveformBars = voiceEnvelope.waveformBars
                        )
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                    frameIndex++
                    onProgress((frameIndex.toFloat() / totalFrames.toFloat()) * 0.92f)
                } else if (!videoEosSent) {
                    videoEncoder.signalEndOfInputStream()
                    videoEosSent = true
                }

                if (!audioEosSent) {
                    val inIdx = audioEncoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = audioEncoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            if (pcmSampleCursor >= clippedSamples.size) {
                                val ptsUs = (pcmSampleCursor.toLong() * 1_000_000L) / sampleRate
                                audioEncoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                audioEosSent = true
                            } else {
                                val maxShorts = inBuf.remaining() / 2
                                val count = min(maxShorts, clippedSamples.size - pcmSampleCursor)
                                val ptsUs = (pcmSampleCursor.toLong() * 1_000_000L) / sampleRate
                                val little = inBuf.order(ByteOrder.LITTLE_ENDIAN)
                                for (s in 0 until count) {
                                    little.putShort(clippedSamples[pcmSampleCursor + s])
                                }
                                pcmSampleCursor += count
                                audioEncoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                            }
                        }
                    }
                }

                while (!videoDone) {
                    val outIdx = videoEncoder.dequeueOutputBuffer(videoInfo, 0)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrackIdx = mediaMuxer.addTrack(videoEncoder.outputFormat)
                            tryStartMuxer()
                        }
                        outIdx >= 0 -> {
                            val outBuf = videoEncoder.getOutputBuffer(outIdx)
                            if (outBuf != null && videoInfo.size > 0 &&
                                (videoInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                            ) {
                                outBuf.position(videoInfo.offset)
                                outBuf.limit(videoInfo.offset + videoInfo.size)
                                if (muxerStarted) {
                                    mediaMuxer.writeSampleData(videoTrackIdx, outBuf, videoInfo)
                                } else {
                                    val copy = ByteArray(videoInfo.size)
                                    outBuf.get(copy)
                                    val infoCopy = MediaCodec.BufferInfo().apply {
                                        set(0, videoInfo.size, videoInfo.presentationTimeUs, videoInfo.flags)
                                    }
                                    bufferedVideoSamples.add(copy to infoCopy)
                                }
                            }
                            videoEncoder.releaseOutputBuffer(outIdx, false)
                            if ((videoInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                videoDone = true
                            }
                        }
                    }
                }

                while (!audioDone) {
                    val outIdx = audioEncoder.dequeueOutputBuffer(audioInfo, 0)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            audioTrackIdx = mediaMuxer.addTrack(audioEncoder.outputFormat)
                            tryStartMuxer()
                        }
                        outIdx >= 0 -> {
                            val outBuf = audioEncoder.getOutputBuffer(outIdx)
                            if (outBuf != null && audioInfo.size > 0 &&
                                (audioInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                            ) {
                                outBuf.position(audioInfo.offset)
                                outBuf.limit(audioInfo.offset + audioInfo.size)
                                if (muxerStarted) {
                                    mediaMuxer.writeSampleData(audioTrackIdx, outBuf, audioInfo)
                                } else {
                                    val copy = ByteArray(audioInfo.size)
                                    outBuf.get(copy)
                                    val infoCopy = MediaCodec.BufferInfo().apply {
                                        set(0, audioInfo.size, audioInfo.presentationTimeUs, audioInfo.flags)
                                    }
                                    bufferedAudioSamples.add(copy to infoCopy)
                                }
                            }
                            audioEncoder.releaseOutputBuffer(outIdx, false)
                            if ((audioInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                audioDone = true
                            }
                        }
                    }
                }
            }

            onProgress(1f)
            if (muxerStarted) {
                mediaMuxer.stop()
                muxerStarted = false
            }
            mediaMuxer.release()
            muxer = null

            if (!tempFile.renameTo(outputFile)) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }
            return outputFile
        } catch (t: Throwable) {
            tempFile.delete()
            outputFile.delete()
            throw t
        } finally {
            runCatching { videoEncoder?.stop() }
            runCatching { videoEncoder?.release() }
            runCatching { audioEncoder?.stop() }
            runCatching { audioEncoder?.release() }
            runCatching { inputSurface?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            renderer.release()
        }
    }
}
