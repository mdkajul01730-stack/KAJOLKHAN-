package com.example.audio

import android.content.Context
import com.example.model.BackgroundMusicPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

object AudioMixer {

    suspend fun createMusicOnlyWav(
        context: Context,
        musicPreset: BackgroundMusicPreset,
        customMusicWavFile: File?,
        durationMs: Long,
        musicVolume: Float
    ): File = withContext(Dispatchers.Default) {
        val sampleRate = WavAudioUtils.SAMPLE_RATE
        val clampedMs = durationMs.coerceIn(5_000L, WavAudioUtils.MAX_DURATION_MS)
        val totalSamples = ((clampedMs * sampleRate) / 1000L).toInt().coerceAtLeast(sampleRate)

        val effectivePreset = if (musicPreset == BackgroundMusicPreset.NONE) {
            BackgroundMusicPreset.PIANO_EMOTIONAL
        } else {
            musicPreset
        }

        val musicSamples = loadOrGenerateMusic(
            preset = effectivePreset,
            customMusicWavFile = customMusicWavFile,
            sampleRate = sampleRate,
            targetSamples = totalSamples
        )

        val gain = (musicVolume * 1.45f).coerceIn(0.25f, 0.95f)
        val fadeInSamples = (sampleRate * 0.55f).toInt().coerceAtLeast(1)
        val fadeOutSamples = (sampleRate * 1.3f).toInt().coerceAtLeast(1)
        val out = ShortArray(totalSamples)

        for (i in 0 until totalSamples) {
            val mRaw = musicSamples[i % musicSamples.size] / 32768.0
            val fadeIn = if (i < fadeInSamples) i.toDouble() / fadeInSamples else 1.0
            val distFromEnd = totalSamples - 1 - i
            val fadeOut = if (distFromEnd < fadeOutSamples) distFromEnd.toDouble() / fadeOutSamples else 1.0
            val env = min(fadeIn, fadeOut).coerceIn(0.0, 1.0)
            val shaped = tanh(mRaw * gain * env * 1.1) / 1.1
            out[i] = (shaped * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
        val outFile = File(mediaDir, "music_only_${System.currentTimeMillis()}.wav")
        WavAudioUtils.writePcmShortsToWav(out, outFile, sampleRate)
        outFile
    }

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
        val musicSamples = loadOrGenerateMusic(
            preset = musicPreset,
            customMusicWavFile = customMusicWavFile,
            sampleRate = sampleRate,
            targetSamples = totalSamples
        )
        if (musicSamples.isEmpty()) return@withContext voiceWavFile

        // Normalize voice peak gently so speech always sits clearly above music
        var maxVoicePeak = 0.0
        for (s in voiceSamples) {
            val a = abs(s / 32768.0)
            if (a > maxVoicePeak) maxVoicePeak = a
        }
        val hasVoice = maxVoicePeak > 0.01
        val voiceGain = if (hasVoice) min(2.4, 0.85 / max(maxVoicePeak, 0.05)) else 0.0

        val gain = if (hasVoice) musicVolume.coerceIn(0f, 0.85f) else (musicVolume * 1.45f).coerceIn(0.35f, 0.92f)
        val fadeInSamples = (sampleRate * 0.45f).toInt().coerceAtLeast(1)
        val fadeOutSamples = (sampleRate * 1.1f).toInt().coerceAtLeast(1)
        val mixed = ShortArray(totalSamples)

        // Smooth envelope follower for sidechain ducking (swells smoothly during [Music] breaks)
        var speechEnv = 0.0
        val attackCoeff = 0.008
        val releaseCoeff = 0.0008

        for (i in 0 until totalSamples) {
            val v = (voiceSamples[i] / 32768.0) * voiceGain
            val mRaw = musicSamples[i % musicSamples.size] / 32768.0

            val absV = abs(v)
            speechEnv = if (absV > speechEnv) {
                speechEnv + attackCoeff * (absV - speechEnv)
            } else {
                speechEnv + releaseCoeff * (absV - speechEnv)
            }

            val fadeIn = if (i < fadeInSamples) i.toDouble() / fadeInSamples else 1.0
            val distFromEnd = totalSamples - 1 - i
            val fadeOut = if (distFromEnd < fadeOutSamples) distFromEnd.toDouble() / fadeOutSamples else 1.0
            val env = min(fadeIn, fadeOut).coerceIn(0.0, 1.0)

            // Duck music smoothly down to ~34% when voice is active
            val duck = (1.0 - speechEnv * 1.35).coerceIn(0.34, 1.0)
            val combined = v + (mRaw * gain * env * duck)
            val softClipped = tanh(combined * 1.06) / 1.06
            mixed[i] = (softClipped * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
        val outFile = File(mediaDir, "mixed_${System.currentTimeMillis()}.wav")
        WavAudioUtils.writePcmShortsToWav(mixed, outFile, sampleRate)
        outFile
    }

    private fun loadOrGenerateMusic(
        preset: BackgroundMusicPreset,
        customMusicWavFile: File?,
        sampleRate: Int,
        targetSamples: Int
    ): ShortArray {
        return when (preset) {
            BackgroundMusicPreset.NONE -> ShortArray(0)
            BackgroundMusicPreset.LOFI_WARM -> generateLofiLoop(sampleRate, targetSamples)
            BackgroundMusicPreset.PIANO_EMOTIONAL -> generateEmotionalPianoLoop(sampleRate, targetSamples)
            BackgroundMusicPreset.ACOUSTIC_CHILL -> generateAcousticChillLoop(sampleRate, targetSamples)
            BackgroundMusicPreset.AMBIENT_PAD -> generateAmbientPadLoop(sampleRate, targetSamples)
            BackgroundMusicPreset.CUSTOM_FILE -> {
                val file = customMusicWavFile
                if (file == null || !file.exists()) {
                    generateLofiLoop(sampleRate, targetSamples)
                } else {
                    val (_, rawMusic) = WavAudioUtils.readWavPcmSamples(file)
                    if (rawMusic.isEmpty()) generateLofiLoop(sampleRate, targetSamples) else rawMusic
                }
            }
        }
    }

    private fun generateLofiLoop(sampleRate: Int, length: Int): ShortArray {
        val loopSamples = min(length, sampleRate * 8)
        val out = ShortArray(loopSamples)
        val chords = arrayOf(
            doubleArrayOf(130.81, 261.63, 329.63, 392.00, 493.88), // Cmaj7 + bass
            doubleArrayOf(110.00, 220.00, 261.63, 329.63, 392.00), // Am7
            doubleArrayOf(87.31, 174.61, 220.00, 261.63, 329.63),  // Fmaj7
            doubleArrayOf(98.00, 196.00, 246.94, 293.66, 329.63)   // G6
        )
        val chordLen = sampleRate * 2
        val beatLen = sampleRate / 2

        for (i in 0 until loopSamples) {
            val chordIdx = (i / chordLen) % chords.size
            val inChord = (i % chordLen).toDouble() / sampleRate
            val attack = (inChord / 0.05).coerceIn(0.0, 1.0)
            val decay = exp(-inChord * 0.95)
            val chordEnv = attack * decay
            val t = i.toDouble() / sampleRate

            var tone = sin(2.0 * PI * chords[chordIdx][0] * t) * 0.34 // Warm bass root
            for (c in 1 until chords[chordIdx].size) {
                val freq = chords[chordIdx][c]
                val trem = 0.88 + 0.12 * sin(2.0 * PI * 3.2 * t)
                tone += sin(2.0 * PI * freq * t) * 0.20 * trem
                tone += sin(2.0 * PI * (freq * 2.0) * t) * 0.045 * exp(-inChord * 3.0)
            }

            val beatIdx = (i / beatLen) % 4
            val inBeat = (i % beatLen).toDouble() / sampleRate
            val kick = if (beatIdx == 0 || beatIdx == 2) {
                val kFreq = 54.0 + 95.0 * exp(-inBeat * 28.0)
                sin(2.0 * PI * kFreq * inBeat) * exp(-inBeat * 13.0) * 0.32
            } else {
                0.0
            }
            val snare = if (beatIdx == 1 || beatIdx == 3) {
                val fizz = sin(2.0 * PI * 380.0 * inBeat) * 0.4 + sin(2.0 * PI * 910.0 * inBeat) * 0.25
                fizz * exp(-inBeat * 28.0) * 0.14
            } else {
                0.0
            }

            val sample = tanh((tone * chordEnv * 0.65 + kick + snare) * 0.95) * 0.72
            out[i] = (sample * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun generateEmotionalPianoLoop(sampleRate: Int, length: Int): ShortArray {
        // 8-second expressive Am -> F -> C -> G arpeggiated piano progression
        val loopSamples = min(length, sampleRate * 8)
        val out = ShortArray(loopSamples)
        val arpeggios = arrayOf(
            doubleArrayOf(220.00, 329.63, 440.00, 523.25), // Am
            doubleArrayOf(174.61, 261.63, 349.23, 440.00), // F
            doubleArrayOf(130.81, 261.63, 329.63, 392.00), // C
            doubleArrayOf(196.00, 293.66, 392.00, 493.88)  // G
        )
        val chordLen = sampleRate * 2
        val noteLen = sampleRate / 2

        for (i in 0 until loopSamples) {
            val chordIdx = (i / chordLen) % arpeggios.size
            val inChord = (i % chordLen).toDouble() / sampleRate
            val t = i.toDouble() / sampleRate

            // Sustained warm bass octave
            val bassFreq = arpeggios[chordIdx][0] * 0.5
            var sum = sin(2.0 * PI * bassFreq * t) * exp(-inChord * 0.65) * 0.28

            // Overlapping piano arpeggio notes with natural hammer harmonics + sustain tail
            val notes = arpeggios[chordIdx]
            for (nIdx in notes.indices) {
                val noteStart = nIdx * (noteLen.toDouble() / sampleRate)
                val dt = inChord - noteStart
                if (dt >= 0.0) {
                    val f = notes[nIdx]
                    val hammer = (dt / 0.012).coerceIn(0.0, 1.0)
                    val sustain = exp(-dt * 1.45)
                    val pianoBody = sin(2.0 * PI * f * t) * 0.72 +
                        sin(2.0 * PI * (f * 2.0) * t) * 0.22 * exp(-dt * 2.2) +
                        sin(2.0 * PI * (f * 3.0) * t) * 0.08 * exp(-dt * 3.6)
                    sum += pianoBody * hammer * sustain * 0.26
                }
            }

            val sample = tanh(sum * 1.1) * 0.78
            out[i] = (sample * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun generateAcousticChillLoop(sampleRate: Int, length: Int): ShortArray {
        val loopSamples = min(length, sampleRate * 8)
        val out = ShortArray(loopSamples)
        val chords = arrayOf(
            doubleArrayOf(146.83, 220.00, 293.66, 369.99), // D
            doubleArrayOf(110.00, 220.00, 277.18, 329.63), // A
            doubleArrayOf(123.47, 246.94, 293.66, 369.99), // Bm
            doubleArrayOf(98.00, 196.00, 246.94, 293.66)   // G
        )
        val chordLen = sampleRate * 2
        val pluckLen = sampleRate / 4 // 16th-note fingerpicking feel

        for (i in 0 until loopSamples) {
            val chordIdx = (i / chordLen) % chords.size
            val inChord = (i % chordLen).toDouble() / sampleRate
            val pluckStep = (i / pluckLen) % 8
            val inPluck = (i % pluckLen).toDouble() / sampleRate
            val t = i.toDouble() / sampleRate

            val pattern = intArrayOf(0, 1, 2, 3, 2, 1, 3, 2)
            val noteFreq = chords[chordIdx][pattern[pluckStep]]
            val pluckAttack = (inPluck / 0.008).coerceIn(0.0, 1.0)
            val pluckDecay = exp(-inPluck * 5.2)
            val stringTone = sin(2.0 * PI * noteFreq * t) * 0.65 +
                sin(2.0 * PI * (noteFreq * 2.0) * t) * 0.26 * exp(-inPluck * 7.5) +
                sin(2.0 * PI * (noteFreq * 3.0) * t) * 0.10 * exp(-inPluck * 10.0)

            val bassNote = chords[chordIdx][0] * 0.5
            val bass = sin(2.0 * PI * bassNote * t) * exp(-inChord * 1.1) * 0.24

            // Gentle acoustic body tap on beats 2 & 6
            val tap = if (pluckStep == 2 || pluckStep == 6) {
                sin(2.0 * PI * 115.0 * inPluck) * exp(-inPluck * 32.0) * 0.16
            } else {
                0.0
            }

            val sample = tanh((stringTone * pluckAttack * pluckDecay * 0.45 + bass + tap) * 1.1) * 0.76
            out[i] = (sample * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun generateAmbientPadLoop(sampleRate: Int, length: Int): ShortArray {
        val loopSamples = min(length, sampleRate * 8)
        val out = ShortArray(loopSamples)
        val notes = doubleArrayOf(130.81, 196.00, 246.94, 293.66, 329.63)
        for (i in 0 until loopSamples) {
            val t = i.toDouble() / sampleRate
            val swell = 0.60 + 0.40 * sin(2.0 * PI * 0.25 * t)
            var sum = 0.0
            for ((idx, f) in notes.withIndex()) {
                val detune = 1.0 + (idx - 2) * 0.0025
                sum += sin(2.0 * PI * f * detune * t) * (0.22 - idx * 0.02)
            }
            val sample = tanh(sum * swell * 0.9) * 0.74
            out[i] = (sample * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
