package com.personalassistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personalassistant.data.api.ChatRepository
import com.personalassistant.data.api.ProviderClient
import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.db.ChatSessionEntity
import com.personalassistant.data.memory.MemoryManager
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.data.prefs.SecureKeyStore
import com.personalassistant.data.search.PublicWebSearch
import com.personalassistant.data.translate.Translator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class InterruptionAndroidTest {
    @Test fun interruptedStreamRetainsPartialReply() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = AppPreferences(context)
        val oldProvider = prefs.activeProviderId.first()
        val oldModel = prefs.selectedModel("ollama")
        val oldTranslate = prefs.translationEnabled.first()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val server = MockWebServer()
        try {
            server.start(11434)
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n" + " ".repeat(3000))
                .throttleBody(10, 100, TimeUnit.MILLISECONDS))
            prefs.setActiveProvider("ollama"); prefs.setSelectedModel("ollama", "test-model"); prefs.setTranslationEnabled(false)
            val id = db.chatSessionDao().insert(ChatSessionEntity())
            val repository = ChatRepository(ProviderClient(), SecureKeyStore(context), prefs, db,
                MemoryManager(db, prefs), Translator(), PublicWebSearch())
            val received = CompletableDeferred<Unit>()
            val job = launch { repository.sendUserMessage(id, "hello") { if (it.contains("partial")) received.complete(Unit) } }
            withTimeout(20000) { received.await() }
            job.cancelAndJoin()
            val messages = db.messageDao().forSessionOnce(id)
            val reply = messages.single { it.role == "assistant" }.content
            assertTrue(reply.contains("partial")); assertTrue(reply.contains("Stopped by user"))
        } finally {
            prefs.setActiveProvider(oldProvider); prefs.setSelectedModel("ollama", oldModel); prefs.setTranslationEnabled(oldTranslate)
            server.shutdown(); db.close()
        }
    }
}
