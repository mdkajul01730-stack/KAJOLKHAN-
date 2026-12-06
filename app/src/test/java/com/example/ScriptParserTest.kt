package com.example

import com.example.audio.ScriptParser
import com.example.audio.ScriptSegment
import com.example.model.BackgroundMusicPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptParserTest {

    @Test
    fun stripsScriptNumbersAndSpeakerLabelsButKeepsSentenceNumbers() {
        val raw = """
            ১. স্বাগতম বন্ধুরা।
            ২) আমার ২টি কথা বলার আছে।
            দৃশ্য ১: আজকের দিনটি সুন্দর।
            1. Good morning everyone.
            Host: Let us start.
        """.trimIndent()

        val parsed = ScriptParser.parse(raw)
        val spoken = parsed.cleanSpokenPreview

        assertFalse(parsed.hasMusicCue)
        assertTrue(spoken.contains("স্বাগতম বন্ধুরা"))
        assertTrue(spoken.contains("আমার ২টি কথা বলার আছে"))
        assertTrue(spoken.contains("আজকের দিনটি সুন্দর"))
        assertTrue(spoken.contains("Good morning everyone"))
        assertTrue(spoken.contains("Let us start"))
        assertFalse(spoken.contains("১."))
        assertFalse(spoken.contains("২)"))
        assertFalse(spoken.contains("1."))
        assertFalse(spoken.contains("দৃশ্য"))
        assertFalse(spoken.contains("Host:"))
    }

    @Test
    fun convertsMusicCuesIntoMusicBreaksWithoutSpeakingThem() {
        val raw = """
            ১. এখন মিউজিক বাজবে
            স্বাগতম বন্ধুরা।
            [এখন মিউজিক]
            ২. জীবন কখনো থেমে থাকে না।
            (পিয়ানো মিউজিক ৪ সেকেন্ড)
            ৩. সামনে এগিয়ে চলুন।
        """.trimIndent()

        val parsed = ScriptParser.parse(raw)

        assertTrue(parsed.hasMusicCue)
        assertEquals(BackgroundMusicPreset.PIANO_EMOTIONAL, parsed.suggestedPreset)
        assertFalse(parsed.cleanSpokenPreview.contains("মিউজিক"))
        assertFalse(parsed.cleanSpokenPreview.contains("এখন"))
        assertFalse(parsed.cleanSpokenPreview.contains("১."))
        assertFalse(parsed.cleanSpokenPreview.contains("২."))
        assertFalse(parsed.cleanSpokenPreview.contains("৩."))

        val breaks = parsed.segments.filterIsInstance<ScriptSegment.MusicBreak>()
        val speeches = parsed.segments.filterIsInstance<ScriptSegment.Speech>()
        assertEquals(3, breaks.size)
        assertEquals(3, speeches.size)
        assertEquals(4000L, breaks[2].durationMs)
    }

    @Test
    fun splitsInlineMusicCueCleanly() {
        val raw = "হ্যালো বন্ধুরা [Music] কেমন আছেন সবাই?"
        val parsed = ScriptParser.parse(raw)

        assertTrue(parsed.hasMusicCue)
        assertEquals(3, parsed.segments.size)
        assertTrue(parsed.segments[0] is ScriptSegment.Speech)
        assertTrue(parsed.segments[1] is ScriptSegment.MusicBreak)
        assertTrue(parsed.segments[2] is ScriptSegment.Speech)
        assertEquals("হ্যালো বন্ধুরা", (parsed.segments[0] as ScriptSegment.Speech).spokenText)
        assertEquals("কেমন আছেন সবাই?", (parsed.segments[2] as ScriptSegment.Speech).spokenText)
    }

    @Test
    fun ignoresStandaloneNumberLines() {
        val raw = """
            ১, ২
            এখন মিউজিক
            ১
            সুন্দর একটি দিন।
        """.trimIndent()

        val parsed = ScriptParser.parse(raw)
        assertTrue(parsed.hasMusicCue)
        assertEquals("সুন্দর একটি দিন।", parsed.cleanSpokenPreview)
    }
}
