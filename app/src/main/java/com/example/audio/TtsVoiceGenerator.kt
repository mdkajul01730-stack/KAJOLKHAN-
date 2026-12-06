package com.example.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.model.BackgroundMusicPreset
import com.example.model.TimedCaptionSegment
import com.example.model.TtsLanguageOption
import com.example.model.TtsVoiceStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

data class TtsSynthesisOutput(
    val audio: DecodedAudioResult,
    val bengaliPackMissing: Boolean = false,
    val hasMusicCue: Boolean = false,
    val suggestedMusicPreset: BackgroundMusicPreset? = null,
    val timedCaptions: List<TimedCaptionSegment> = emptyList(),
    val cleanCaptionSummary: String = ""
)

object TtsVoiceGenerator {

    fun detectPreferredLocale(text: String, option: TtsLanguageOption): Locale {
        return when (option) {
            TtsLanguageOption.BENGALI -> Locale("bn", "BD")
            TtsLanguageOption.ENGLISH -> Locale.US
            TtsLanguageOption.AUTO -> {
                var hasBengali = false
                var hasDevanagari = false
                var hasArabic = false
                for (ch in text) {
                    when (ch.code) {
                        in 0x0980..0x09FF -> hasBengali = true
                        in 0x0900..0x097F -> hasDevanagari = true
                        in 0x0600..0x06FF -> hasArabic = true
                    }
                }
                when {
                    hasBengali -> Locale("bn", "BD")
                    hasDevanagari -> Locale("hi", "IN")
                    hasArabic -> Locale.US
                    else -> Locale.US
                }
            }
        }
    }

    fun buildTimedCaptions(fullText: String, totalDurationMs: Long): List<TimedCaptionSegment> {
        val clean = fullText.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || totalDurationMs <= 0L) return emptyList()

        val words = clean.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()

        // Group into natural 4-6 word subtitle phrases
        val phrases = mutableListOf<String>()
        val current = StringBuilder()
        var wordCount = 0
        for (word in words) {
            if (current.isNotEmpty()) current.append(' ')
            current.append(word)
            wordCount++
            val endsSentence = word.endsWith("।") || word.endsWith(".") || word.endsWith("!") || word.endsWith("?") || word.endsWith(",")
            if (wordCount >= 5 || current.length >= 34 || (endsSentence && wordCount >= 2)) {
                phrases.add(current.toString())
                current.clear()
                wordCount = 0
            }
        }
        if (current.isNotEmpty()) {
            phrases.add(current.toString())
        }

        val totalChars = phrases.sumOf { it.length.coerceAtLeast(1) }.toFloat()
        val segments = mutableListOf<TimedCaptionSegment>()
        var cursorMs = 0L
        phrases.forEachIndexed { idx, phrase ->
            val weight = phrase.length.coerceAtLeast(1) / totalChars
            val segDur = if (idx == phrases.lastIndex) {
                (totalDurationMs - cursorMs).coerceAtLeast(250L)
            } else {
                (totalDurationMs * weight).toLong().coerceAtLeast(300L)
            }
            val endMs = (cursorMs + segDur).coerceAtMost(totalDurationMs)
            segments.add(TimedCaptionSegment(cursorMs, endMs, phrase))
            cursorMs = endMs
        }
        return segments
    }

    suspend fun synthesizeToWav(
        context: Context,
        text: String,
        languageOption: TtsLanguageOption,
        voiceStyle: TtsVoiceStyle,
        speechRate: Float
    ): TtsSynthesisOutput? = withContext(Dispatchers.IO) {
        val rawText = text.trim()
        if (rawText.isEmpty()) return@withContext null

        val parsed = ScriptParser.parse(rawText)
        if (parsed.segments.isEmpty()) return@withContext null

        val hasSpeech = parsed.segments.any { it is ScriptSegment.Speech }
        val sampleRate = WavAudioUtils.SAMPLE_RATE
        val maxSamples = ((WavAudioUtils.MAX_DURATION_MS * sampleRate) / 1000L).toInt()
        val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
        val tempDir = File(context.cacheDir, "tts").apply { mkdirs() }

        // If the script contains ONLY music cues (e.g. "এখন মিউজিক"), build a clean instrumental-only track
        if (!hasSpeech) {
            val totalBreakMs = parsed.segments.filterIsInstance<ScriptSegment.MusicBreak>()
                .sumOf { it.durationMs }
                .coerceIn(3_000L, WavAudioUtils.MAX_DURATION_MS)
            val totalSamples = ((totalBreakMs * sampleRate) / 1000L).toInt().coerceAtLeast(sampleRate)
            val outFile = File(mediaDir, "voice_break_${System.currentTimeMillis()}.wav")
            WavAudioUtils.writePcmShortsToWav(ShortArray(totalSamples), outFile, sampleRate)
            return@withContext TtsSynthesisOutput(
                audio = DecodedAudioResult(outFile, totalBreakMs, wasTrimmed = false),
                bengaliPackMissing = false,
                hasMusicCue = true,
                suggestedMusicPreset = parsed.suggestedPreset ?: BackgroundMusicPreset.PIANO_EMOTIONAL,
                timedCaptions = emptyList(),
                cleanCaptionSummary = ""
            )
        }

        // Open one TextToSpeech engine session and synthesize every Speech segment cleanly
        var bengaliMissing = false
        val initResult = openConfiguredTts(
            context = context,
            sampleText = parsed.cleanSpokenPreview.ifEmpty { rawText },
            languageOption = languageOption,
            voiceStyle = voiceStyle,
            speechRate = speechRate
        )
        val engine = initResult.engine ?: return@withContext null
        bengaliMissing = initResult.bengaliMissing

        val pcmChunks = mutableListOf<ShortArray>()
        val speechRanges = mutableListOf<Triple<Long, Long, String>>()
        var totalSamplesAcc = 0
        var trimmed = false

        try {
            for (segment in parsed.segments) {
                if (totalSamplesAcc >= maxSamples) {
                    trimmed = true
                    break
                }
                when (segment) {
                    is ScriptSegment.MusicBreak -> {
                        val gapSamples = ((segment.durationMs * sampleRate) / 1000L).toInt()
                            .coerceAtLeast(sampleRate / 2)
                        val allowed = min(gapSamples, maxSamples - totalSamplesAcc)
                        if (allowed > 0) {
                            pcmChunks.add(ShortArray(allowed))
                            totalSamplesAcc += allowed
                        }
                        if (allowed < gapSamples) trimmed = true
                    }

                    is ScriptSegment.Speech -> {
                        val segRawFile = File(tempDir, "seg_${System.currentTimeMillis()}_${pcmChunks.size}.wav")
                        val ok = synthesizeUtteranceToFile(engine, segment.spokenText, segRawFile)
                        if (ok && segRawFile.exists() && segRawFile.length() > 44L) {
                            val normalized = AudioImportDecoder.normalizeWavFile(context, segRawFile)
                            segRawFile.delete()
                            if (normalized != null) {
                                val (_, rawPcm) = WavAudioUtils.readWavPcmSamples(normalized.wavFile)
                                normalized.wavFile.delete()
                                val trimmedPcm = trimSilencePadding(rawPcm, sampleRate)
                                if (trimmedPcm.isNotEmpty()) {
                                    val available = maxSamples - totalSamplesAcc
                                    val copyLen = min(trimmedPcm.size, available)
                                    val slice = if (copyLen == trimmedPcm.size) trimmedPcm else trimmedPcm.copyOf(copyLen)
                                    if (copyLen < trimmedPcm.size) trimmed = true

                                    val startMs = (totalSamplesAcc.toLong() * 1000L) / sampleRate
                                    pcmChunks.add(slice)
                                    totalSamplesAcc += slice.size
                                    val endMs = (totalSamplesAcc.toLong() * 1000L) / sampleRate
                                    speechRanges.add(Triple(startMs, endMs, segment.captionText))
                                }
                            }
                        } else {
                            segRawFile.delete()
                        }
                    }
                }
            }
        } finally {
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }

        if (pcmChunks.isEmpty() || totalSamplesAcc == 0) {
            return@withContext null
        }

        val combined = ShortArray(totalSamplesAcc)
        var offset = 0
        for (chunk in pcmChunks) {
            chunk.copyInto(combined, offset)
            offset += chunk.size
        }

        val finalOutFile = File(mediaDir, "tts_${System.currentTimeMillis()}.wav")
        WavAudioUtils.writePcmShortsToWav(combined, finalOutFile, sampleRate)
        applyStudioVoiceMastering(finalOutFile)

        val finalDurationMs = ((combined.size.toLong() * 1000L) / sampleRate).coerceAtLeast(300L)
        val timedCaptions = ScriptParser.buildTimedCaptionsFromSpeechRanges(speechRanges)

        TtsSynthesisOutput(
            audio = DecodedAudioResult(finalOutFile, finalDurationMs, wasTrimmed = trimmed),
            bengaliPackMissing = bengaliMissing,
            hasMusicCue = parsed.hasMusicCue,
            suggestedMusicPreset = parsed.suggestedPreset,
            timedCaptions = timedCaptions,
            cleanCaptionSummary = parsed.cleanSpokenPreview.take(180)
        )
    }

    private data class TtsInitSession(
        val engine: TextToSpeech?,
        val bengaliMissing: Boolean
    )

    private suspend fun openConfiguredTts(
        context: Context,
        sampleText: String,
        languageOption: TtsLanguageOption,
        voiceStyle: TtsVoiceStyle,
        speechRate: Float
    ): TtsInitSession = suspendCancellableCoroutine { cont ->
        var ttsRef: TextToSpeech? = null
        ttsRef = TextToSpeech(context.applicationContext) { status ->
            val engine = ttsRef
            if (status != TextToSpeech.SUCCESS || engine == null) {
                runCatching { engine?.shutdown() }
                if (cont.isActive) cont.resume(TtsInitSession(null, false))
                return@TextToSpeech
            }

            var bengaliMissing = false
            val preferredLocale = detectPreferredLocale(sampleText, languageOption)
            val targetLocale: Locale = when {
                engine.isLanguageAvailable(preferredLocale) >= TextToSpeech.LANG_AVAILABLE -> preferredLocale
                preferredLocale.language == "bn" -> {
                    val altBn = Locale("bn", "IN")
                    if (engine.isLanguageAvailable(altBn) >= TextToSpeech.LANG_AVAILABLE) {
                        altBn
                    } else {
                        bengaliMissing = true
                        Locale.US
                    }
                }
                else -> Locale.US
            }
            engine.language = targetLocale

            val chosenVoice = pickBestVoice(engine, targetLocale, voiceStyle.preferFemale)
            if (chosenVoice != null) {
                runCatching { engine.voice = chosenVoice }
            }

            val pitch = when {
                chosenVoice != null && voiceStyle.preferFemale == true -> 1.03f
                chosenVoice != null && voiceStyle.preferFemale == false -> 0.92f
                else -> voiceStyle.basePitch
            }
            engine.setPitch(pitch.coerceIn(0.75f, 1.30f))
            engine.setSpeechRate((speechRate * voiceStyle.rateMultiplier).coerceIn(0.65f, 1.45f))

            if (cont.isActive) {
                cont.resume(TtsInitSession(engine, bengaliMissing))
            } else {
                runCatching { engine.shutdown() }
            }
        }

        cont.invokeOnCancellation {
            runCatching { ttsRef?.stop() }
            runCatching { ttsRef?.shutdown() }
        }
    }

    private suspend fun synthesizeUtteranceToFile(
        engine: TextToSpeech,
        spokenText: String,
        outFile: File
    ): Boolean = suspendCancellableCoroutine { cont ->
        val utteranceId = "fv_seg_${System.currentTimeMillis()}_${spokenText.hashCode()}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == utteranceId && cont.isActive) cont.resume(true)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId && cont.isActive) cont.resume(false)
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && cont.isActive) cont.resume(false)
            }
        })

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val res = engine.synthesizeToFile(spokenText, params, outFile, utteranceId)
        if (res != TextToSpeech.SUCCESS && cont.isActive) {
            cont.resume(false)
        }
    }

    private fun trimSilencePadding(samples: ShortArray, sampleRate: Int): ShortArray {
        if (samples.isEmpty()) return samples
        val threshold = 180
        var first = 0
        while (first < samples.size && abs(samples[first].toInt()) < threshold) {
            first++
        }
        if (first >= samples.size) return samples
        var last = samples.lastIndex
        while (last > first && abs(samples[last].toInt()) < threshold) {
            last--
        }
        val pad = (sampleRate * 0.09f).toInt()
        val start = max(0, first - pad)
        val end = min(samples.size, last + 1 + pad)
        return samples.copyOfRange(start, end)
    }

    private fun pickBestVoice(engine: TextToSpeech, targetLocale: Locale, preferFemale: Boolean?): Voice? {
        val voices = runCatching { engine.voices }.getOrNull() ?: return null
        val candidates = voices.filter { v ->
            v.locale.language.equals(targetLocale.language, ignoreCase = true) &&
                !v.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }
        if (candidates.isEmpty()) return null

        return candidates.maxByOrNull { v ->
            var score = 0
            if (v.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 20
            score += when {
                v.quality >= Voice.QUALITY_VERY_HIGH -> 100
                v.quality >= Voice.QUALITY_HIGH -> 70
                v.quality >= Voice.QUALITY_NORMAL -> 35
                else -> 5
            }
            if (!v.isNetworkConnectionRequired) score += 15
            val lower = v.name.lowercase()
            if (lower.contains("neural") || lower.contains("wavenet") || lower.contains("sfg") || lower.contains("x-")) {
                score += 25
            }
            if (preferFemale != null) {
                val soundsFemale = lower.contains("female") || lower.contains("-f-") || lower.contains("sfg") || lower.contains("bnf") || lower.contains("tpf")
                val soundsMale = lower.contains("male") || lower.contains("-m-") || lower.contains("ban") || lower.contains("tpd") || lower.contains("iom")
                if (preferFemale && soundsFemale) score += 30
                if (!preferFemale && soundsMale) score += 30
            }
            score
        }
    }

    private fun applyStudioVoiceMastering(wavFile: File): File {
        val (sampleRate, samples) = WavAudioUtils.readWavPcmSamples(wavFile)
        if (samples.isEmpty()) return wavFile

        val n = samples.size
        val delay1 = (sampleRate * 0.017f).toInt().coerceAtLeast(1)
        val delay2 = (sampleRate * 0.031f).toInt().coerceAtLeast(1)

        val processed = DoubleArray(n)
        var lowShelf = 0.0
        var prevIn = 0.0
        var maxPeak = 0.02

        for (i in 0 until n) {
            val x = samples[i] / 32768.0
            val deHarsh = x * 0.78 + prevIn * 0.22
            prevIn = x

            lowShelf += 0.026 * (deHarsh - lowShelf)
            var y = deHarsh + lowShelf * 0.28

            val ref1 = if (i >= delay1) processed[i - delay1] else 0.0
            val ref2 = if (i >= delay2) processed[i - delay2] else 0.0
            y += ref1 * 0.055 + ref2 * 0.035

            processed[i] = y
            val a = abs(y)
            if (a > maxPeak) maxPeak = a
        }

        val targetPeak = 0.84
        val gain = min(3.4, targetPeak / maxPeak)
        val out = ShortArray(n)
        for (i in 0 until n) {
            val boosted = processed[i] * gain
            val limited = tanh(boosted * 1.08) / 1.08
            out[i] = (limited * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        WavAudioUtils.writePcmShortsToWav(out, wavFile, sampleRate)
        return wavFile
    }
}
