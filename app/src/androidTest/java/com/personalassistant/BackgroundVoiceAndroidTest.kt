package com.personalassistant

import android.Manifest
import android.provider.Settings
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.personalassistant.ui.voice.BackgroundVoice
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BackgroundVoiceAndroidTest {
    @get:Rule(order = 0) val microphone = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test fun overlayServiceSurvivesActivityStopAndStopsExplicitly() = runBlocking {
        val context = compose.activity
        val shell = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun command(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(shell.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        val granted = command("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        val status = command("appops get ${context.packageName} SYSTEM_ALERT_WINDOW")
        assertTrue("Overlay permission should be granted in the emulator. $granted $status", Settings.canDrawOverlays(context))
        try {
            compose.runOnUiThread { assertTrue(BackgroundVoice.start(context)) }
            withTimeout(15000) { while (!BackgroundVoice.ready.value) delay(50) }
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue("Service should remain active when the activity stops", BackgroundVoice.enabled.value)
        } finally {
            BackgroundVoice.stop(context)
            withTimeout(15000) { while (BackgroundVoice.enabled.value) delay(50) }
        }
        assertFalse(BackgroundVoice.ready.value)
    }
}
