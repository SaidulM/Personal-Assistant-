package com.personalassistant

import android.Manifest
import androidx.test.rule.GrantPermissionRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class LiveScreenAndroidTest {
    @get:Rule(order = 0) val permission = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test fun liveControlsAndSubtitleAreaAreVisible() {
        compose.onNodeWithContentDescription("Live voice").performClick()
        compose.onNodeWithText("Subtitles will appear here.").assertIsDisplayed()
        compose.onAllNodes(hasText("Pause") or hasText("Start live voice")).assertCountEquals(1)
    }

    @Test fun liveCanBeMinimizedToInAppControl() {
        compose.onNodeWithContentDescription("Live voice").performClick()
        compose.onNodeWithContentDescription("Minimize live voice").performClick()
        compose.onNodeWithContentDescription("Toggle voice bubble").performClick()
        compose.onNodeWithText("Only while this app is open").assertIsDisplayed()
        compose.onNodeWithContentDescription("Toggle voice bubble").performClick()
        compose.onNodeWithText("Only while this app is open").assertDoesNotExist()
        compose.onNodeWithContentDescription("Toggle voice bubble").performClick()
        compose.onNodeWithText("End").performClick()
    }

    @Test fun speechSettingsBackDoesNotSilentlyStartListening() {
        compose.onNodeWithContentDescription("Live voice").performClick()
        compose.onNodeWithText("Speech settings").performClick()
        compose.onNodeWithContentDescription("Go back").performClick()
        compose.onNodeWithText("Start live voice").assertIsDisplayed()
    }
}
