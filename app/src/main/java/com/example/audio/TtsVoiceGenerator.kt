package com.example.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.model.TimedCaptionSegment
import com.example.model.TtsLanguageOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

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
                    hasArabic -> Locale("ar", "SA")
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
        speechRate: Float
    ): DecodedAudioResult? = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return@withContext null

        val tempDir = File(context.cacheDir, "tts").apply { mkdirs() }
        val rawTtsFile = File(tempDir, "raw_tts_${System.currentTimeMillis()}.wav")

        val synthesizedOk = suspendCancellableCoroutine { cont ->
            var ttsRef: TextToSpeech? = null
            ttsRef = TextToSpeech(context.applicationContext) { status ->
                val engine = ttsRef
                if (status != TextToSpeech.SUCCESS || engine == null) {
                    runCatching { engine?.shutdown() }
                    if (cont.isActive) cont.resume(false)
                    return@TextToSpeech
                }

                val preferredLocale = detectPreferredLocale(cleanText, languageOption)
                val avail = engine.isLanguageAvailable(preferredLocale)
                if (avail >= TextToSpeech.LANG_AVAILABLE) {
                    engine.language = preferredLocale
                } else if (preferredLocale.language == "bn") {
                    val altBn = Locale("bn", "IN")
                    if (engine.isLanguageAvailable(altBn) >= TextToSpeech.LANG_AVAILABLE) {
                        engine.language = altBn
                    } else {
                        engine.language = Locale.US
                    }
                } else {
                    engine.language = Locale.US
                }

                engine.setSpeechRate(speechRate.coerceIn(0.65f, 1.45f))
                val utteranceId = "fv_tts_${System.currentTimeMillis()}"

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        runCatching { engine.shutdown() }
                        if (cont.isActive) cont.resume(true)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        runCatching { engine.shutdown() }
                        if (cont.isActive) cont.resume(false)
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        runCatching { engine.shutdown() }
                        if (cont.isActive) cont.resume(false)
                    }
                })

                val params = Bundle()
                val res = engine.synthesizeToFile(cleanText, params, rawTtsFile, utteranceId)
                if (res != TextToSpeech.SUCCESS) {
                    runCatching { engine.shutdown() }
                    if (cont.isActive) cont.resume(false)
                }
            }

            cont.invokeOnCancellation {
                runCatching { ttsRef?.stop() }
                runCatching { ttsRef?.shutdown() }
            }
        }

        if (!synthesizedOk || !rawTtsFile.exists() || rawTtsFile.length() <= 44L) {
            rawTtsFile.delete()
            return@withContext null
        }

        val normalized = AudioImportDecoder.normalizeWavFile(context, rawTtsFile)
        rawTtsFile.delete()
        normalized
    }
}
