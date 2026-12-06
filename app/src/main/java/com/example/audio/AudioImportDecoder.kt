package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

data class DecodedAudioResult(
    val wavFile: File,
    val durationMs: Long,
    val wasTrimmed: Boolean
)

object AudioImportDecoder {

    suspend fun decodeUriToWav(context: Context, uri: Uri): DecodedAudioResult? =
        withContext(Dispatchers.IO) {
            val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
            val outFile = File(mediaDir, "imported_${System.currentTimeMillis()}.wav")
            decodeInternal(
                configureExtractor = { extractor -> extractor.setDataSource(context, uri, null) },
                outFile = outFile
            )
        }

    suspend fun normalizeWavFile(context: Context, sourceWav: File): DecodedAudioResult? =
        withContext(Dispatchers.IO) {
            val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
            val outFile = File(mediaDir, "tts_${System.currentTimeMillis()}.wav")
            decodeInternal(
                configureExtractor = { extractor -> extractor.setDataSource(sourceWav.absolutePath) },
                outFile = outFile
            )
        }

    private fun decodeInternal(
        configureExtractor: (MediaExtractor) -> Unit,
        outFile: File
    ): DecodedAudioResult? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            configureExtractor(extractor)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return null
            extractor.selectTrack(audioTrackIndex)

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var srcSampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                WavAudioUtils.SAMPLE_RATE
            }
            var srcChannels = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                1
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var trimmed = false
            val maxSrcMicros = WavAudioUtils.MAX_DURATION_MS * 1000L
            val rawPcmStream = ByteArrayOutputStream()
            val maxExpectedSrcBytes = ((WavAudioUtils.MAX_DURATION_MS + 500L) * 48000L * 4L) / 1000L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (sampleSize < 0 || sampleTimeUs > maxSrcMicros) {
                                if (sampleTimeUs > maxSrcMicros) trimmed = true
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            if (rawPcmStream.size() < maxExpectedSrcBytes) {
                                rawPcmStream.write(chunk)
                            } else {
                                trimmed = true
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawBytes = rawPcmStream.toByteArray()
            if (rawBytes.isEmpty()) return null

            val totalShortCount = rawBytes.size / 2
            val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
            val srcMonoCount = totalShortCount / srcChannels.coerceAtLeast(1)
            val monoSrc = ShortArray(srcMonoCount)
            for (i in 0 until srcMonoCount) {
                var sum = 0
                for (c in 0 until srcChannels.coerceAtLeast(1)) {
                    sum += bb.getShort().toInt()
                }
                monoSrc[i] = (sum / srcChannels.coerceAtLeast(1)).toShort()
            }

            val resampled = resampleMono(monoSrc, srcSampleRate, WavAudioUtils.SAMPLE_RATE)
            val maxOutSamples = ((WavAudioUtils.MAX_DURATION_MS * WavAudioUtils.SAMPLE_RATE) / 1000L).toInt()
            val finalSamples = if (resampled.size > maxOutSamples) {
                trimmed = true
                resampled.copyOf(maxOutSamples)
            } else {
                resampled
            }

            WavAudioUtils.writePcmShortsToWav(finalSamples, outFile, WavAudioUtils.SAMPLE_RATE)
            val durationMs = (finalSamples.size.toLong() * 1000L) / WavAudioUtils.SAMPLE_RATE
            DecodedAudioResult(outFile, durationMs, trimmed)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resampleMono(input: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (input.isEmpty() || srcRate == dstRate) return input
        val outLen = ((input.size.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        val ratio = (input.size - 1).toDouble() / (outLen - 1).coerceAtLeast(1).toDouble()
        for (i in 0 until outLen) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, input.size - 1)
            val idx1 = min(input.size - 1, idx0 + 1)
            val frac = pos - idx0
            val sample = input[idx0] * (1.0 - frac) + input[idx1] * frac
            out[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
