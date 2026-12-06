package com.example.audio

import com.example.model.AudioEnvelope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object WavAudioUtils {

    const val SAMPLE_RATE = 44100
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val MAX_DURATION_MS = 60_000L

    fun writeWavHeader(out: RandomAccessFile, totalAudioLen: Long, sampleRate: Int = SAMPLE_RATE) {
        val totalDataLen = totalAudioLen + 36
        val byteRate = sampleRate * CHANNELS * BITS_PER_SAMPLE / 8L

        val header = ByteArray(44)
        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = ((totalDataLen shr 8) and 0xff).toByte()
        header[6] = ((totalDataLen shr 16) and 0xff).toByte()
        header[7] = ((totalDataLen shr 24) and 0xff).toByte()
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        header[16] = 16
        header[17] = 0
        header[18] = 0
        header[19] = 0
        header[20] = 1
        header[21] = 0
        header[22] = CHANNELS.toByte()
        header[23] = 0
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = ((sampleRate shr 8) and 0xff).toByte()
        header[26] = ((sampleRate shr 16) and 0xff).toByte()
        header[27] = ((sampleRate shr 24) and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        header[32] = (CHANNELS * BITS_PER_SAMPLE / 8).toByte()
        header[33] = 0
        header[34] = BITS_PER_SAMPLE.toByte()
        header[35] = 0
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        header[40] = (totalAudioLen and 0xff).toByte()
        header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
        header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
        header[43] = ((totalAudioLen shr 24) and 0xff).toByte()

        out.seek(0)
        out.write(header)
    }

    fun readWavPcmSamples(wavFile: File): Pair<Int, ShortArray> {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return SAMPLE_RATE to ShortArray(0)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val sampleRate = bb.getInt(24).takeIf { it in 8000..96000 } ?: SAMPLE_RATE
        // Locate 'data' chunk robustly
        var offset = 12
        var dataOffset = 44
        var dataSize = bytes.size - 44
        while (offset + 8 <= bytes.size) {
            val id = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(offset + 4)
            if (id == "data") {
                dataOffset = offset + 8
                dataSize = min(chunkSize, bytes.size - dataOffset)
                break
            }
            offset += 8 + max(0, chunkSize)
            if (offset % 2 != 0) offset++
        }
        val sampleCount = (dataSize / 2).coerceAtLeast(0)
        val samples = ShortArray(sampleCount)
        val dataBuf = ByteBuffer.wrap(bytes, dataOffset, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            samples[i] = dataBuf.getShort()
        }
        return sampleRate to samples
    }

    suspend fun analyzeWavEnvelope(wavFile: File, fps: Int = 30): AudioEnvelope = withContext(Dispatchers.Default) {
        val (sampleRate, samples) = readWavPcmSamples(wavFile)
        if (samples.isEmpty()) {
            return@withContext AudioEnvelope(
                sampleRate = sampleRate,
                durationMs = 0L,
                fps = fps,
                opennessFrames = FloatArray(0),
                widthModFrames = FloatArray(0),
                waveformBars = List(48) { 0.08f }
            )
        }

        val durationMs = ((samples.size.toLong() * 1000L) / sampleRate).coerceIn(100L, MAX_DURATION_MS)
        val frameCount = max(1, ((durationMs * fps) / 1000L).toInt())
        val samplesPerFrame = max(1, sampleRate / fps)

        val rawRms = FloatArray(frameCount)
        val rawZcr = FloatArray(frameCount)
        var maxRms = 0.02f

        for (f in 0 until frameCount) {
            val start = (f.toLong() * samplesPerFrame).toInt().coerceAtMost(samples.size - 1)
            val end = min(samples.size, start + samplesPerFrame)
            var sumSq = 0.0
            var zeroCrossings = 0
            var prev = samples[start].toInt()
            for (i in start until end) {
                val norm = samples[i] / 32768.0
                sumSq += norm * norm
                val curr = samples[i].toInt()
                if ((curr >= 0 && prev < 0) || (curr < 0 && prev >= 0)) {
                    zeroCrossings++
                }
                prev = curr
            }
            val count = max(1, end - start)
            val rms = sqrt(sumSq / count).toFloat()
            rawRms[f] = rms
            rawZcr[f] = (zeroCrossings.toFloat() / count.toFloat()).coerceIn(0f, 1f)
            if (rms > maxRms) maxRms = rms
        }

        // Use 92nd percentile RMS so single mic clicks never flatten normal speech lip movement
        val sortedRms = rawRms.sortedArray()
        val refIdx = ((sortedRms.size - 1) * 0.92f).toInt().coerceIn(0, sortedRms.lastIndex)
        val referenceRms = max(sortedRms[refIdx], maxRms * 0.45f)

        val openness = FloatArray(frameCount)
        val widthMod = FloatArray(frameCount)
        val normScale = 1f / max(referenceRms * 0.85f, 0.032f)
        var prevOpen = 0f
        var prevWidth = 0f

        for (f in 0 until frameCount) {
            val normalized = (rawRms[f] * normScale).coerceIn(0f, 1.15f)
            val gated = if (normalized < 0.06f) 0f else ((normalized - 0.06f) / 0.94f).coerceIn(0f, 1f)
            val expressive = kotlin.math.sqrt(gated.toDouble()).toFloat() * 0.55f + gated * 0.45f
            // Fast attack, smooth natural release
            val smoothed = if (expressive > prevOpen) {
                prevOpen * 0.28f + expressive * 0.72f
            } else {
                prevOpen * 0.62f + expressive * 0.38f
            }
            openness[f] = smoothed.coerceIn(0f, 1f)
            prevOpen = openness[f]

            val targetWidth = ((rawZcr[f] - 0.09f) * 3.8f).coerceIn(-0.45f, 0.85f) * smoothed
            prevWidth = prevWidth * 0.55f + targetWidth * 0.45f
            widthMod[f] = prevWidth
        }

        // Build 48-bar visual waveform
        val barCount = 48
        val bars = List(barCount) { b ->
            val fStart = (b * frameCount) / barCount
            val fEnd = max(fStart + 1, ((b + 1) * frameCount) / barCount)
            var peak = 0f
            for (f in fStart until min(frameCount, fEnd)) {
                peak = max(peak, openness[f])
            }
            peak.coerceIn(0.06f, 1f)
        }

        AudioEnvelope(
            sampleRate = sampleRate,
            durationMs = durationMs,
            fps = fps,
            opennessFrames = openness,
            widthModFrames = widthMod,
            waveformBars = bars
        )
    }

    fun writePcmShortsToWav(samples: ShortArray, outFile: File, sampleRate: Int = SAMPLE_RATE) {
        outFile.parentFile?.mkdirs()
        RandomAccessFile(outFile, "rw").use { raf ->
            raf.setLength(0)
            val byteBuffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) {
                byteBuffer.putShort(s)
            }
            val payload = byteBuffer.array()
            writeWavHeader(raf, payload.size.toLong(), sampleRate)
            raf.seek(44)
            raf.write(payload)
        }
    }
}
