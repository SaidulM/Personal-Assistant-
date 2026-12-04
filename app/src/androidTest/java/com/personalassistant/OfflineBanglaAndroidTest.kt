package com.personalassistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personalassistant.data.speech.BanglaModelInstaller
import com.personalassistant.data.speech.OfflineBanglaTranscriber
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class OfflineBanglaAndroidTest {
    @Test fun bundledFixtureTranscribesLocallyWithoutAnApiKey() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val model = BanglaModelInstaller(context)
        val sample = File(context.filesDir, "bn-test.wav")
        // CI installs the pinned real model and upstream sample; local runs may omit them.
        assumeTrue("Offline model fixture not installed", model.isReady() && sample.isFile)
        val result = OfflineBanglaTranscriber(model).transcribe(sample.readBytes())
        assertTrue("Expected Bengali transcription, got: $result", result.any { it in '\u0980'..'\u09ff' })
    }
}
