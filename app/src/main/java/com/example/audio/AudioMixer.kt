package com.example.audio

import android.content.Context
import com.example.model.BackgroundMusicPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

object AudioMixer {

    suspend fun mixVoiceWithMusic(
        context: Context,
        voiceWavFile: File,
        musicPreset: BackgroundMusicPreset,
        customMusicWavFile: File?,
        musicVolume: Float
    ): File = withContext(Dispatchers.Default) {
        if (musicPreset == BackgroundMusicPreset.NONE) return@withContext voiceWavFile

        val (sampleRate, voiceSamples) = WavAudioUtils.readWavPcmSamples(voiceWavFile)
        if (voiceSamples.isEmpty()) return@withContext voiceWavFile

        val totalSamples = voiceSamples.size
        val musicSamples: ShortArray = when (musicPreset) {
            BackgroundMusicPreset.NONE -> return@withContext voiceWavFile
            BackgroundMusicPreset.LOFI_WARM -> generateLofiLoop(sampleRate, totalSamples)
            BackgroundMusicPreset.AMBIENT_PAD -> generateAmbientPadLoop(sampleRate, totalSamples)
            BackgroundMusicPreset.CUSTOM_FILE -> {
                val file = customMusicWavFile
                if (file == null || !file.exists()) return@withContext voiceWavFile
                val (_, rawMusic) = WavAudioUtils.readWavPcmSamples(file)
                if (rawMusic.isEmpty()) return@withContext voiceWavFile
                rawMusic
            }
        }

        val gain = musicVolume.coerceIn(0f, 0.9f)
        val fadeInSamples = (sampleRate * 0.45f).toInt().coerceAtLeast(1)
        val fadeOutSamples = (sampleRate * 1.1f).toInt().coerceAtLeast(1)
        val mixed = ShortArray(totalSamples)

        for (i in 0 until totalSamples) {
            val v = voiceSamples[i] / 32768.0
            val mRaw = musicSamples[i % musicSamples.size] / 32768.0

            val fadeIn = if (i < fadeInSamples) i.toDouble() / fadeInSamples else 1.0
            val distFromEnd = totalSamples - 1 - i
            val fadeOut = if (distFromEnd < fadeOutSamples) distFromEnd.toDouble() / fadeOutSamples else 1.0
            val env = min(fadeIn, fadeOut).coerceIn(0.0, 1.0)

            // Subtle auto-ducking when voice is loud so speech always stays crisp
            val voiceDuck = (1.0 - (kotlin.math.abs(v) * 0.45)).coerceIn(0.55, 1.0)
            val combined = v + (mRaw * gain * env * voiceDuck)
            val softClipped = tanh(combined * 1.05) / 1.05
            mixed[i] = (softClipped * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
        val outFile = File(mediaDir, "mixed_${System.currentTimeMillis()}.wav")
        WavAudioUtils.writePcmShortsToWav(mixed, outFile, sampleRate)
        outFile
    }

    private fun generateLofiLoop(sampleRate: Int, length: Int): ShortArray {
        // 8-second warm electric piano chord loop (Cmaj7 -> Am7 -> Fmaj7 -> G6)
        val loopSamples = min(length, sampleRate * 8)
        val out = ShortArray(loopSamples)
        val chords = arrayOf(
            doubleArrayOf(261.63, 329.63, 392.00, 493.88), // Cmaj7
            doubleArrayOf(220.00, 261.63, 329.63, 392.00), // Am7
            doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
            doubleArrayOf(196.00, 246.94, 293.66, 329.63)  // G6
        )
        val chordLen = sampleRate * 2
        val beatLen = sampleRate / 2 // 120 BPM

        for (i in 0 until loopSamples) {
            val chordIdx = (i / chordLen) % chords.size
            val inChord = (i % chordLen).toDouble() / sampleRate
            val attack = (inChord / 0.06).coerceIn(0.0, 1.0)
            val decay = exp(-inChord * 1.15)
            val chordEnv = attack * decay

            val t = i.toDouble() / sampleRate
            var tone = 0.0
            for (freq in chords[chordIdx]) {
                tone += sin(2.0 * PI * freq * t) * 0.22
                tone += sin(2.0 * PI * (freq * 2.0) * t) * 0.05 * exp(-inChord * 2.5)
            }

            // Soft lo-fi pulse kick on beats 0 & 2
            val beatIdx = (i / beatLen) % 4
            val inBeat = (i % beatLen).toDouble() / sampleRate
            val kick = if (beatIdx == 0 || beatIdx == 2) {
                val kFreq = 58.0 + 90.0 * exp(-inBeat * 28.0)
                sin(2.0 * PI * kFreq * inBeat) * exp(-inBeat * 14.0) * 0.28
            } else {
                0.0
            }

            val sample = (tone * chordEnv * 0.55 + kick) * 0.65
            out[i] = (sample * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun generateAmbientPadLoop(sampleRate: Int, length: Int): ShortArray {
        val loopSamples = min(length, sampleRate * 8)
        val out = ShortArray(loopSamples)
        val notes = doubleArrayOf(130.81, 196.00, 246.94, 293.66, 329.63) // C3-G3-B3-D4-E4 lush pad
        for (i in 0 until loopSamples) {
            val t = i.toDouble() / sampleRate
            val lfo = 0.65 + 0.35 * sin(2.0 * PI * 0.25 * t)
            var sum = 0.0
            for ((idx, f) in notes.withIndex()) {
                val detune = 1.0 + (idx - 2) * 0.0022
                sum += sin(2.0 * PI * f * detune * t) * (0.20 - idx * 0.02)
            }
            val sample = sum * lfo * 0.65
            out[i] = (sample * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
