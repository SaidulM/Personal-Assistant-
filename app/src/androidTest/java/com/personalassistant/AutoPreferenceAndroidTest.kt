package com.personalassistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personalassistant.data.prefs.AppPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoPreferenceAndroidTest {
    @Test fun staleDiscoveryCannotRestorePaidChoiceAfterOptOut() = runBlocking {
        val prefs = AppPreferences(ApplicationProvider.getApplicationContext<Context>())
        val provider = "audit_test_provider"
        prefs.setPaidAutoEnabled(provider, true)
        prefs.setDiscoveredAutoModel(provider, "paid", true)
        assertEquals("paid", prefs.discoveredAutoModel(provider))
        prefs.setPaidAutoEnabled(provider, false)
        prefs.setDiscoveredAutoModel(provider, "stale-paid", true)
        assertNull(prefs.discoveredAutoModel(provider))
        prefs.setDiscoveredAutoModel(provider, "free", false)
        assertEquals("free", prefs.discoveredAutoModel(provider))
        prefs.setDiscoveredAutoModel(provider, null)
    }
}
