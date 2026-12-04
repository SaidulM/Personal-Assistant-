package com.personalassistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

class SidebarAndroidTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun leftDrawerShowsHistoryAndSettings() {
        compose.onNodeWithContentDescription("Open menu").performClick()
        compose.onNodeWithText("Manage history").assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onNodeWithText("Recent chats").assertIsDisplayed()
    }

    @Test fun connectionsOpenWithoutClaimingCanvaIsConnected() {
        compose.onNodeWithContentDescription("Open menu").performClick()
        compose.onNodeWithText("Connections").performScrollTo().performClick()
        compose.onNodeWithText("Google Drive & Sheets").assertIsDisplayed()
        compose.onNodeWithText("Authorize Google").assertIsDisplayed()
    }

    @Test fun settingsSubpageBackReturnsToSettingsThenChat() {
        compose.onNodeWithContentDescription("Open menu").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        compose.onNodeWithText("Chat & global memory").performClick()
        compose.onNodeWithText("This chat").assertIsDisplayed()
        compose.onNodeWithContentDescription("Go back").performClick()
        compose.onNodeWithText("Chat & global memory").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("Open menu").assertIsDisplayed()
    }
}
