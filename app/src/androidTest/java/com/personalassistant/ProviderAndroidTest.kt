package com.personalassistant

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personalassistant.data.api.*
import com.personalassistant.data.agent.langChainStream
import com.personalassistant.data.agent.SessionSnapshotMemory
import com.personalassistant.data.agent.HistoryRetriever
import com.personalassistant.data.db.MessageEntity
import dev.langchain4j.rag.query.Query
import dev.langchain4j.data.message.UserMessage
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProviderAndroidTest {
    @Test fun langchainAndProviderStreamingWorkOnAndroid() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"Hello from mock\"}}]}\n\ndata: [DONE]\n\n"))
            // localhost is explicitly permitted by network security config.
            val provider = Provider("test", "Test", "test", "http://localhost:${server.port}/v1",
                AuthStyle.BEARER, listOf(ModelInfo("model", "model", true)), "model",
                keyHint = "", keyHelpUrl = "")
            val message = UserMessage.from("Hello")
            val memory = SessionSnapshotMemory(9)
            memory.add(message)
            assertEquals("Hello", (memory.messages().first() as UserMessage).singleText())
            val retrieved = HistoryRetriever(listOf(MessageEntity(sessionId = 9, role = "user", content = "Bengali language preference")))
                .retrieve(Query.from("Bengali"))
            assertEquals(1, retrieved.size)
            val response = langChainStream(ProviderClient(), provider, "model", "test-key",
                listOf(ChatMessageDto("user", message.singleText())), 0.7).toList().joinToString("")
            assertEquals("Hello from mock", response)
            assertEquals("Bearer test-key", server.takeRequest().getHeader("Authorization"))
        } finally { server.shutdown() }
    }
}
