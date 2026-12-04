package com.personalassistant.data

import com.personalassistant.data.api.*
import com.personalassistant.data.agent.langChainStream
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class ProviderClientTest {
    private fun provider(url: String) = Provider(
        id = "test", name = "Test", description = "test", baseUrl = url,
        authStyle = AuthStyle.BEARER, models = listOf(ModelInfo("model", "Model", true)),
        bestModelId = "model", keyHint = "", keyHelpUrl = ""
    )
    @Test fun streamingUsesCorrectAuthAndParsesTokens() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n" +
                "data: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}\n\n" +
                "data: [DONE]\n\n"))
            val chunks = langChainStream(ProviderClient(), provider(server.url("/v1").toString()), "model", "secret",
                listOf(ChatMessageDto("user", "test")), 0.7).toList()
            assertEquals("Hello world", chunks.joinToString(""))
            val request = server.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            assertEquals("Bearer secret", request.getHeader("Authorization"))
            assertTrue(request.body.readUtf8().contains("\"stream\":true"))
        } finally { server.shutdown() }
    }
    @Test fun providerErrorIsNotAFalseSuccess() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
            try {
                ProviderClient().streamChat(provider(server.url("/v1").toString()), "model", "key",
                    listOf(ChatMessageDto("user", "hi")), 0.7).toList()
                fail("expected error")
            } catch (e: ProviderException) { assertEquals(429, e.statusCode) }
        } finally { server.shutdown() }
    }
    @Test fun openRouterValidatesCredentialsUsingAuthenticatedEndpoint() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
            val p = provider(server.url("/api/v1").toString()).copy(id = "openrouter")
            assertFalse(ProviderClient().validateKey(p, "not-a-valid-key"))
            val request = server.takeRequest()
            assertEquals("/api/v1/auth/key", request.path)
            assertEquals("Bearer not-a-valid-key", request.getHeader("Authorization"))
        } finally { server.shutdown() }
    }

    @Test fun modelDiscoveryPaginatesAndDoesNotInventModels() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setBody("{\"data\":[{\"id\":\"model-a\"}],\"has_more\":true,\"last_id\":\"model-a\"}"))
            server.enqueue(MockResponse().setBody("{\"data\":[{\"id\":\"model-b\"}],\"has_more\":false}"))
            val result = ProviderClient().discoverModelIds(provider(server.url("/v1").toString()), "key")
            assertEquals(listOf("model-a", "model-b"), result.getOrThrow())
            assertEquals("/v1/models", server.takeRequest().path)
            assertEquals("/v1/models?after_id=model-a", server.takeRequest().path)
            server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
            assertTrue(ProviderClient().discoverModelIds(provider(server.url("/v1").toString()), "key").isFailure)
        } finally { server.shutdown() }
    }


    @Test fun truncatedStreamIsNotSuccessful() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n"))
            val chunks = mutableListOf<String>()
            try {
                ProviderClient().streamChat(provider(server.url("/v1").toString()), "model", "key",
                    listOf(ChatMessageDto("user", "hi")), 0.7).collect { chunks.add(it) }
                fail("expected interruption")
            } catch (e: ProviderException) { assertTrue(e.partialResponse) }
            assertEquals(listOf("partial"), chunks)
        } finally { server.shutdown() }
    }

    @Test fun finishReasonCanTerminateWithoutDone() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}\n\n"))
            assertEquals(listOf("ok"), ProviderClient().streamChat(provider(server.url("/v1").toString()), "model", "key",
                listOf(ChatMessageDto("user", "hi")), 0.7).toList())
        } finally { server.shutdown() }
    }

    @Test fun outputLimitIsReportedAsIncompleteWithoutRetry() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"cut\"},\"finish_reason\":\"length\"}]}\n\n"))
            try {
                ProviderClient().streamChat(provider(server.url("/v1").toString()), "model", "key",
                    listOf(ChatMessageDto("user", "hi")), 0.7).toList()
                fail("expected incomplete reply")
            } catch (e: ProviderException) { assertTrue(e.partialResponse); assertFalse(e.retryable) }
        } finally { server.shutdown() }
    }

    @Test fun newerReasoningModelsOmitUnsupportedTemperature() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"))
            val p = provider(server.url("/v1").toString()).copy(id = "openai")
            ProviderClient().streamChat(p, "gpt-6.2-astra", "key", listOf(ChatMessageDto("user", "hi")), 0.7).toList()
            assertFalse(server.takeRequest().body.readUtf8().contains("temperature"))
            server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"))
            ProviderClient().streamChat(p.copy(id = "openrouter"), "openai/gpt-6.2-astra", "key", listOf(ChatMessageDto("user", "hi")), 0.7).toList()
            assertFalse(server.takeRequest().body.readUtf8().contains("temperature"))
            server.enqueue(MockResponse().setBody("data: {\"type\":\"content_block_delta\",\"delta\":{\"text\":\"ok\"}}\n\ndata: {\"type\":\"message_stop\"}\n\n"))
            val anthropic = p.copy(id = "anthropic", authStyle = AuthStyle.ANTHROPIC)
            ProviderClient().streamChat(anthropic, "claude-opus-5-5", "key", listOf(ChatMessageDto("user", "hi")), 0.7).toList()
            assertFalse(server.takeRequest().body.readUtf8().contains("temperature"))
        } finally { server.shutdown() }
    }
}
