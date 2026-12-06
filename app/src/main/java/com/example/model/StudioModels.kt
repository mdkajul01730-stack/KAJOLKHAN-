package com.example.model

import android.graphics.Color
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import com.example.R

data class NormPoint(
    val x: Float,
    val y: Float
)

data class FaceLandmarksNormalized(
    val leftEye: NormPoint = NormPoint(0.40f, 0.38f),
    val rightEye: NormPoint = NormPoint(0.60f, 0.38f),
    val noseBase: NormPoint = NormPoint(0.50f, 0.50f),
    val mouthLeft: NormPoint = NormPoint(0.42f, 0.62f),
    val mouthRight: NormPoint = NormPoint(0.58f, 0.62f),
    val mouthCenter: NormPoint = NormPoint(0.50f, 0.61f),
    val mouthBottom: NormPoint = NormPoint(0.50f, 0.65f),
    val faceCenterX: Float = 0.50f,
    val faceCenterY: Float = 0.48f,
    val faceWidth: Float = 0.48f,
    val faceHeight: Float = 0.58f,
    val eyelidColorArgb: Int = Color.rgb(188, 144, 118),
    val lipTintArgb: Int = Color.rgb(164, 96, 94),
    val isAutoDetected: Boolean = false
)

enum class VideoAspectRatio(
    val widthPx: Int,
    val heightPx: Int,
    val labelKey: String
) {
    PORTRAIT_9_16(1080, 1920, "9:16 Full HD"),
    SQUARE_1_1(1080, 1080, "1:1 Full HD"),
    LANDSCAPE_16_9(1920, 1080, "16:9 Full HD")
}

enum class VoiceSourceMode {
    RECORD,
    IMPORT,
    TTS,
    MUSIC_TEXT
}

enum class TtsLanguageOption {
    AUTO,
    BENGALI,
    ENGLISH
}

enum class TtsVoiceStyle(
    @StringRes val labelResId: Int,
    val basePitch: Float,
    val rateMultiplier: Float,
    val preferFemale: Boolean?
) {
    NATURAL_FEMALE(R.string.voice_style_female, 1.08f, 0.98f, true),
    NATURAL_MALE(R.string.voice_style_male, 0.88f, 0.96f, false),
    STORYTELLER(R.string.voice_style_story, 0.94f, 0.90f, null),
    ENERGETIC(R.string.voice_style_energetic, 1.04f, 1.06f, null)
}

enum class CaptionFontStyle(
    @FontRes val fontResId: Int,
    @StringRes val labelResId: Int
) {
    HIND_SILIGURI(R.font.hind_siliguri, R.string.font_hind),
    OUTFIT(R.font.outfit, R.string.font_outfit),
    PLAYFAIR(R.font.playfair_display, R.string.font_playfair),
    BEBAS_NEUE(R.font.bebas_neue, R.string.font_bebas),
    JETBRAINS_MONO(R.font.jetbrains_mono, R.string.font_mono)
}

enum class BackgroundMusicPreset(
    @StringRes val labelResId: Int
) {
    NONE(R.string.music_none),
    LOFI_WARM(R.string.music_lofi),
    PIANO_EMOTIONAL(R.string.music_piano),
    ACOUSTIC_CHILL(R.string.music_acoustic),
    AMBIENT_PAD(R.string.music_ambient),
    CUSTOM_FILE(R.string.music_pick_file)
}

data class TimedCaptionSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class AudioEnvelope(
    val sampleRate: Int,
    val durationMs: Long,
    val fps: Int,
    val opennessFrames: FloatArray,
    val widthModFrames: FloatArray,
    val waveformBars: List<Float>
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioEnvelope) return false
        return sampleRate == other.sampleRate &&
            durationMs == other.durationMs &&
            fps == other.fps &&
            opennessFrames.contentEquals(other.opennessFrames) &&
            widthModFrames.contentEquals(other.widthModFrames) &&
            waveformBars == other.waveformBars
    }

    override fun hashCode(): Int {
        var result = sampleRate
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + fps
        result = 31 * result + opennessFrames.contentHashCode()
        result = 31 * result + widthModFrames.contentHashCode()
        result = 31 * result + waveformBars.hashCode()
        return result
    }
}
