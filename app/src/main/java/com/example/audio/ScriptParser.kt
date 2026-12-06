package com.example.audio

import com.example.model.BackgroundMusicPreset
import com.example.model.TimedCaptionSegment
import kotlin.math.max

sealed class ScriptSegment {
    data class Speech(
        val spokenText: String,
        val captionText: String
    ) : ScriptSegment()

    data class MusicBreak(
        val durationMs: Long,
        val suggestedPreset: BackgroundMusicPreset? = null
    ) : ScriptSegment()
}

data class ParsedScript(
    val segments: List<ScriptSegment>,
    val hasMusicCue: Boolean,
    val suggestedPreset: BackgroundMusicPreset?,
    val cleanSpokenPreview: String
)

object ScriptParser {

    // Leading list / script markers like "1.", "২.", "1)", "(১)", "[2]", "১।", "এক.", "Two:"
    private val leadingNumberRegex = Regex(
        "^\\s*(?:" +
            "[\\[\\(\\{]?[0-9০-৯]{1,3}[\\]\\)\\.\\):।\\-–—]+\\s*" +
            "|(?:এক|দুই|তিন|চার|পাঁচ|ছয়|ছয়|সাত|আট|নয়|নয়|দশ|one|two|three|four|five|six|seven|eight|nine|ten)[\\.:\\)।" + "\\-–—]+\\s+" +
            "|(?:scene|part|step|line|verse|para|clip|দৃশ্য|অংশ|পর্ব|ধাপ|লাইন|প্যারা)\\s*[0-9০-৯]*\\s*[:\\-–—\\.।)]\\s*" +
            "|(?:voice|narrator|speaker|host|caption|text|ভয়েস|ভয়েস|কণ্ঠ|কথা|বক্তা|উপস্থাপক|লেখা|ক্যাপশন)\\s*[0-9০-৯]*\\s*[:\\-–—]\\s*" +
            "|[•\\*\\-–—👉✅🎵🎶🎤#]+\\s+" +
            ")+",
        RegexOption.IGNORE_CASE
    )

    // Standalone line that is ONLY numbers/list markers/dividers (e.g. "1.", "১, ২", "১ ২", "---")
    private val standaloneNumberOrDividerRegex = Regex(
        "^\\s*(?:(?:[\\[\\(\\{]?[0-9০-৯]{1,3}[\\]\\)\\.\\):।,\\-–—\\s]*)+|[\\-–—\\*=~_•🎵🎶🎤#]+|এক|দুই|তিন|চার|পাঁচ|one|two|three)\\s*$",
        RegexOption.IGNORE_CASE
    )

    // Inline bracketed stage cues: [ ... ], ( ... ), { ... }, 【 ... 】
    private val inlineBracketRegex = Regex("(\\[[^\\]]{1,80}\\]|\\([^\\)]{1,80}\\)|\\{[^\\}]{1,80}\\}|【[^】]{1,80}】)")

    // Trailing duration inside a music cue e.g. "3s", "5 sec", "৪ সেকেন্ড"
    private val durationRegex = Regex("([0-9০-৯]{1,2})\\s*(?:s|sec|secs|second|seconds|সেকেন্ড|সে\\.?)", RegexOption.IGNORE_CASE)

    // Core music/pause cue keywords
    private val musicKeywords = listOf(
        "music", "bgm", "bg music", "background music", "instrumental", "soundtrack",
        "piano", "lofi", "lo-fi", "acoustic", "guitar", "ambient", "beat", "song", "tune", "melody",
        "মিউজিক", "ব্যাকগ্রাউন্ড", "বাজনা", "সুর", "গান", "পিয়ানো", "পিয়ানো", "গিটার", "অ্যাকোস্টিক", "লো-ফাই",
        "বাজবে", "চলবে", "বাজাও", "শুরু হবে", "দিতে হবে"
    )

    private val pauseKeywords = listOf(
        "pause", "break", "silence", "wait", "breath", "beat drop",
        "বিরতি", "থামুন", "থামবে", "অপেক্ষা", "নীরবতা", "চুপ"
    )

    private val nonSpokenDirectionKeywords = musicKeywords + pauseKeywords + listOf(
        "slow", "slowly", "soft", "softly", "emotional", "smile", "laugh", "sigh", "happy", "sad",
        "intro", "outro", "cut", "fade", "effect", "sfx",
        "ধীরে", "আস্তে", "হাসি", "দীর্ঘশ্বাস", "আবেগ", "দুঃখ", "খুশি", "ইন্ট্রো", "আউট্রো"
    )

    fun parse(rawInput: String): ParsedScript {
        if (rawInput.isBlank()) {
            return ParsedScript(emptyList(), hasMusicCue = false, suggestedPreset = null, cleanSpokenPreview = "")
        }

        val rawSegments = mutableListOf<ScriptSegment>()
        var hasMusicCue = false
        var detectedPreset: BackgroundMusicPreset? = null

        val lines = rawInput.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        for (rawLine in lines) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue

            // Remove markdown bold/italic wrappers
            line = line.replace("**", "").replace("__", "").replace("`", "").trim()

            // Iteratively strip leading list numbers / scene labels / speaker prefixes
            while (true) {
                val stripped = leadingNumberRegex.replaceFirst(line, "").trim()
                if (stripped == line) break
                line = stripped
            }

            if (line.isEmpty() || standaloneNumberOrDividerRegex.matches(line)) {
                continue
            }

            // If the whole remaining line is a standalone music or pause cue (even without brackets)
            val wholeCue = parseMusicOrPauseCue(line)
            if (wholeCue != null) {
                hasMusicCue = hasMusicCue || wholeCue.isMusic
                if (wholeCue.preset != null && detectedPreset == null) {
                    detectedPreset = wholeCue.preset
                }
                rawSegments.add(ScriptSegment.MusicBreak(wholeCue.durationMs, wholeCue.preset))
                continue
            }

            // Otherwise scan for inline bracketed cues OR inline sentence-level music directives
            val matches = inlineBracketRegex.findAll(line).toList()
            if (matches.isEmpty()) {
                splitLineByMusicClauses(line, rawSegments) { cue ->
                    hasMusicCue = hasMusicCue || cue.isMusic
                    if (cue.preset != null && detectedPreset == null) {
                        detectedPreset = cue.preset
                    }
                }
            } else {
                var cursor = 0
                for (match in matches) {
                    val before = line.substring(cursor, match.range.first).trim()
                    if (before.isNotEmpty()) {
                        splitLineByMusicClauses(before, rawSegments) { cue ->
                            hasMusicCue = hasMusicCue || cue.isMusic
                            if (cue.preset != null && detectedPreset == null) {
                                detectedPreset = cue.preset
                            }
                        }
                    }

                    val bracketText = match.value
                    val inner = bracketText.substring(1, bracketText.length - 1).trim()
                    val cue = parseMusicOrPauseCue(inner)
                    if (cue != null) {
                        hasMusicCue = hasMusicCue || cue.isMusic
                        if (cue.preset != null && detectedPreset == null) {
                            detectedPreset = cue.preset
                        }
                        rawSegments.add(ScriptSegment.MusicBreak(cue.durationMs, cue.preset))
                    } else if (isNonSpokenBracket(bracketText, inner)) {
                        // Silently skip non-spoken stage/number brackets like [slow] or (১)
                    } else {
                        val cleanedInner = cleanSpokenChunk(inner)
                        if (cleanedInner.isNotEmpty()) {
                            rawSegments.add(ScriptSegment.Speech(cleanedInner, cleanedInner))
                        }
                    }
                    cursor = match.range.last + 1
                }
                if (cursor < line.length) {
                    val tail = line.substring(cursor).trim()
                    if (tail.isNotEmpty()) {
                        splitLineByMusicClauses(tail, rawSegments) { cue ->
                            hasMusicCue = hasMusicCue || cue.isMusic
                            if (cue.preset != null && detectedPreset == null) {
                                detectedPreset = cue.preset
                            }
                        }
                    }
                }
            }
        }

        // Merge consecutive Speech segments or consecutive MusicBreak segments cleanly
        val merged = mutableListOf<ScriptSegment>()
        for (seg in rawSegments) {
            val prev = merged.lastOrNull()
            when {
                seg is ScriptSegment.Speech && prev is ScriptSegment.Speech -> {
                    val joiner = if (prev.spokenText.endsWith("।") ||
                        prev.spokenText.endsWith(".") ||
                        prev.spokenText.endsWith("!") ||
                        prev.spokenText.endsWith("?")
                    ) {
                        " "
                    } else {
                        "। "
                    }
                    merged[merged.lastIndex] = ScriptSegment.Speech(
                        spokenText = "${prev.spokenText}$joiner${seg.spokenText}",
                        captionText = "${prev.captionText} ${seg.captionText}"
                    )
                }
                seg is ScriptSegment.MusicBreak && prev is ScriptSegment.MusicBreak -> {
                    merged[merged.lastIndex] = ScriptSegment.MusicBreak(
                        durationMs = max(prev.durationMs, seg.durationMs),
                        suggestedPreset = prev.suggestedPreset ?: seg.suggestedPreset
                    )
                }
                else -> merged.add(seg)
            }
        }

        val preview = merged.filterIsInstance<ScriptSegment.Speech>()
            .joinToString(" ") { it.captionText }
            .trim()

        return ParsedScript(
            segments = merged,
            hasMusicCue = hasMusicCue,
            suggestedPreset = detectedPreset,
            cleanSpokenPreview = preview
        )
    }

    fun stripForDisplay(rawInput: String): String {
        val parsed = parse(rawInput)
        return parsed.cleanSpokenPreview
    }

    fun buildTimedCaptionsFromSpeechRanges(
        ranges: List<Triple<Long, Long, String>>
    ): List<TimedCaptionSegment> {
        val out = mutableListOf<TimedCaptionSegment>()
        for ((startMs, endMs, captionText) in ranges) {
            val span = (endMs - startMs).coerceAtLeast(300L)
            val sub = TtsVoiceGenerator.buildTimedCaptions(captionText, span)
            sub.forEach { seg ->
                out.add(
                    TimedCaptionSegment(
                        startMs = startMs + seg.startMs,
                        endMs = (startMs + seg.endMs).coerceAtMost(endMs),
                        text = seg.text
                    )
                )
            }
        }
        return out
    }

    private fun splitLineByMusicClauses(
        text: String,
        out: MutableList<ScriptSegment>,
        onCueFound: (CueMatch) -> Unit
    ) {
        // Split on sentence boundaries while keeping delimiters to preserve punctuation
        val clauses = text.split(Regex("(?<=[।\\.!\\?;])\\s+"))
        for (rawClause in clauses) {
            var clause = rawClause.trim()
            if (clause.isEmpty()) continue
            while (true) {
                val stripped = leadingNumberRegex.replaceFirst(clause, "").trim()
                if (stripped == clause) break
                clause = stripped
            }
            if (clause.isEmpty() || standaloneNumberOrDividerRegex.matches(clause)) continue

            val cue = parseMusicOrPauseCue(clause)
            if (cue != null) {
                onCueFound(cue)
                out.add(ScriptSegment.MusicBreak(cue.durationMs, cue.preset))
            } else {
                val cleaned = cleanSpokenChunk(clause)
                if (cleaned.isNotEmpty()) {
                    out.add(ScriptSegment.Speech(cleaned, cleaned))
                }
            }
        }
    }

    private fun cleanSpokenChunk(raw: String): String {
        var text = raw.trim()
        while (true) {
            val stripped = leadingNumberRegex.replaceFirst(text, "").trim()
            if (stripped == text) break
            text = stripped
        }
        text = text.replace(Regex("\\s+"), " ").trim()
        if (standaloneNumberOrDividerRegex.matches(text)) return ""
        return text
    }

    private fun isNonSpokenBracket(fullBracket: String, inner: String): Boolean {
        // Square brackets [like this] or 【like this】 are almost universally stage directions in scripts
        if (fullBracket.startsWith("[") || fullBracket.startsWith("【") || fullBracket.startsWith("{")) {
            return true
        }
        if (standaloneNumberOrDividerRegex.matches(inner)) return true
        val lower = inner.lowercase()
        return nonSpokenDirectionKeywords.any { lower.contains(it) } && inner.split(" ").size <= 8
    }

    private data class CueMatch(
        val durationMs: Long,
        val isMusic: Boolean,
        val preset: BackgroundMusicPreset?
    )

    private val cueEdgePunctuationRegex = Regex("^[\\s\\[\\]\\(\\)\\{\\}【】\\.।!:\\-–—🎵🎶🎹🎸⏸]+|[\\s\\[\\]\\(\\)\\{\\}【】\\.।!:\\-–—🎵🎶🎹🎸⏸]+$")

    private fun parseMusicOrPauseCue(raw: String): CueMatch? {
        val cleaned = raw
            .replace(cueEdgePunctuationRegex, "")
            .trim()
        if (cleaned.isEmpty()) return null

        val lower = cleaned.lowercase()
        val wordCount = lower.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        // Real stage/music cues are concise directives, never long story paragraphs
        if (wordCount > 10) return null

        val matchesMusic = musicKeywords.any { lower.contains(it) }
        val matchesPause = pauseKeywords.any { lower.contains(it) }
        if (!matchesMusic && !matchesPause) return null

        val startsLikeCue =
            lower.startsWith("মিউজিক") ||
                lower.startsWith("এখন মিউজিক") ||
                lower.startsWith("এখানে মিউজিক") ||
                lower.startsWith("ব্যাকগ্রাউন্ড মিউজিক") ||
                lower.startsWith("music") ||
                lower.startsWith("bgm") ||
                lower.startsWith("background music") ||
                lower.startsWith("play music") ||
                lower.startsWith("now music")

        // Make sure it looks like a cue/directive rather than a story sentence like "I love music"
        val directiveSignal =
            startsLikeCue ||
                lower == "music" ||
                lower == "bgm" ||
                lower == "মিউজিক" ||
                lower == "pause" ||
                lower == "বিরতি" ||
                lower.contains("এখন") ||
                lower.contains("এখানে") ||
                lower.contains("now") ||
                lower.contains("play") ||
                lower.contains("start") ||
                lower.contains("break") ||
                lower.contains("background") ||
                lower.contains("bg ") ||
                lower.contains("bgm") ||
                lower.contains("instrumental") ||
                lower.contains("বাজবে") ||
                lower.contains("চলবে") ||
                lower.contains("বাজাও") ||
                lower.contains("দিতে হবে") ||
                lower.contains("শুরু") ||
                lower.contains("বিরতি") ||
                lower.contains("থাম") ||
                lower.contains("piano") ||
                lower.contains("পিয়ানো") ||
                lower.contains("পিয়ানো") ||
                lower.contains("lofi") ||
                lower.contains("acoustic") ||
                lower.contains("ambient") ||
                lower.contains("pause") ||
                wordCount <= 3

        if (!directiveSignal) return null

        val durationSec = extractDurationSeconds(cleaned)
        val durationMs = if (durationSec != null) {
            (durationSec * 1000L).coerceIn(1000L, 10_000L)
        } else if (matchesMusic) {
            2400L
        } else {
            1200L
        }

        val preset = when {
            lower.contains("piano") || lower.contains("পিয়ানো") || lower.contains("পিয়ানো") -> BackgroundMusicPreset.PIANO_EMOTIONAL
            lower.contains("lofi") || lower.contains("lo-fi") || lower.contains("লো-ফাই") -> BackgroundMusicPreset.LOFI_WARM
            lower.contains("acoustic") || lower.contains("guitar") || lower.contains("অ্যাকোস্টিক") || lower.contains("গিটার") -> BackgroundMusicPreset.ACOUSTIC_CHILL
            lower.contains("ambient") || lower.contains("cinematic") || lower.contains("সিনেম্যাটিক") -> BackgroundMusicPreset.AMBIENT_PAD
            else -> null
        }

        return CueMatch(
            durationMs = durationMs,
            isMusic = matchesMusic,
            preset = preset
        )
    }

    private fun extractDurationSeconds(text: String): Int? {
        val m = durationRegex.find(text) ?: return null
        val normalizedDigits = m.groupValues[1]
            .replace('০', '0')
            .replace('১', '1')
            .replace('২', '2')
            .replace('৩', '3')
            .replace('৪', '4')
            .replace('৫', '5')
            .replace('৬', '6')
            .replace('৭', '7')
            .replace('৮', '8')
            .replace('৯', '9')
        return normalizedDigits.toIntOrNull()
    }
}
