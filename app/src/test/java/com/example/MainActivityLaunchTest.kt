package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityLaunchesAndSwitchesTabsAndLanguageWithoutCrash() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("KAJOLKHAN").assertIsDisplayed()

        // Toggle language (bn <-> en) and verify StudioScreen + launchers remain stable
        composeRule.onNodeWithTag("language_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("KAJOLKHAN").assertIsDisplayed()

        // Navigate to Gallery tab and back to Studio tab
        composeRule.onNodeWithTag("nav_gallery_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_studio_tab").performClick()
        composeRule.waitForIdle()
    }
}
