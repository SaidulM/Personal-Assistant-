package com.personalassistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class LiveScreenAndroidTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun liveControlsAndSubtitleAreaAreVisible() {
        compose.onNodeWithContentDescription("Live voice").performClick()
        compose.onNodeWithText("Subtitles will appear here.").assertIsDisplayed()
        compose.onNodeWithText("Start live voice").assertIsDisplayed()
    }
}
