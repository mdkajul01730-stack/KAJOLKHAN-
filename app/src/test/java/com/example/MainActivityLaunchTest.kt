package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.model.FaceLandmarksNormalized
import com.example.video.FaceAnimatorRenderer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityLaunchesAndSwitchesModesAndTabsWithoutCrash() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("KAJOLKHAN").assertIsDisplayed()

        // Toggle language (bn <-> en)
        composeRule.onNodeWithTag("language_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("KAJOLKHAN").assertIsDisplayed()

        // Scroll Studio LazyColumn to VoiceTrackCard and test Text Voice + Music + Text tabs
        composeRule.onNodeWithTag("studio_lazy_list").performScrollToNode(hasTestTag("tab_tts"))
        composeRule.onNodeWithTag("tab_tts").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_lazy_list").performScrollToNode(hasTestTag("voice_style_natural_female"))
        composeRule.onNodeWithTag("voice_style_natural_female").performScrollTo().assertIsDisplayed()

        // Switch to Music + Text tab (no spoken voice mode)
        composeRule.onNodeWithTag("studio_lazy_list").performScrollToNode(hasTestTag("tab_music_text"))
        composeRule.onNodeWithTag("tab_music_text").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_lazy_list").performScrollToNode(hasTestTag("music_text_input"))
        composeRule.onNodeWithTag("music_text_input").performTextInput("নতুন সকালের শুভেচ্ছা")
        composeRule.onNodeWithTag("studio_lazy_list").performScrollToNode(hasTestTag("apply_music_text_button"))
        composeRule.onNodeWithTag("apply_music_text_button").performClick()

        // Wait for async music generation + envelope analysis on Dispatchers.Default
        composeRule.waitUntil(timeoutMillis = 15_000L) {
            composeRule.onAllNodesWithTag("play_audio_only_button").fetchSemanticsNodes().isNotEmpty()
        }

        // Scroll back up to Stage 1 and verify Play Video preview pill is ready
        composeRule.onNodeWithTag("studio_lazy_list").performScrollToIndex(0)
        composeRule.waitUntil(timeoutMillis = 15_000L) {
            composeRule.onAllNodesWithTag("stage_preview_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("stage_preview_button").assertIsDisplayed()

        // Navigate to Gallery tab and back
        composeRule.onNodeWithTag("nav_gallery_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_studio_tab").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun faceAnimatorRendererRendersSpeakingAndMusicFramesCleanly() {
        val src = Bitmap.createBitmap(400, 500, Bitmap.Config.ARGB_8888)
        val out = Bitmap.createBitmap(450, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val renderer = FaceAnimatorRenderer(
            sourceBitmap = src,
            landmarks = FaceLandmarksNormalized(isAutoDetected = true),
            width = 450,
            height = 800
        )

        renderer.drawFrame(
            canvas = canvas,
            timeSec = 1.2f,
            openness = 0.8f,
            widthMod = 0.3f,
            lipIntensity = 1.2f,
            enableHeadMotion = true,
            animateMouth = true,
            showWaveform = true,
            captionText = "হ্যালো বাংলাদেশ",
            timedCaptions = emptyList(),
            captionTypeface = null,
            waveformBars = List(24) { 0.5f }
        )

        renderer.drawFrame(
            canvas = canvas,
            timeSec = 2.4f,
            openness = 0.6f,
            widthMod = 0f,
            lipIntensity = 1.2f,
            enableHeadMotion = true,
            animateMouth = false,
            showWaveform = true,
            captionText = "শুধু মিউজিক ও লেখা",
            timedCaptions = emptyList(),
            captionTypeface = null,
            waveformBars = List(24) { 0.7f }
        )

        renderer.release()
        assertTrue(!out.isRecycled)
        src.recycle()
        out.recycle()
    }
}
