package com.personalassistant.data

import com.personalassistant.data.api.ProviderException
import com.personalassistant.data.search.BraveSearch
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class BraveSearchTest {
    @Test fun sendsQueryAndTokenAndReturnsOnlyHttpsSources() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setBody("""{"web":{"results":[{"title":"News","url":"https://example.com/a","description":"A snippet"},{"title":"unsafe","url":"http://example.com/","description":"x"}]}}"""))
            val result = BraveSearch(server.url("/web/search").toString()).search("latest বাংলা", "secret")
            assertEquals(1, result.size)
            assertEquals("A snippet", result[0].snippet)
            val request = server.takeRequest()
            assertEquals("secret", request.getHeader("X-Subscription-Token"))
            assertEquals("latest বাংলা", request.requestUrl?.queryParameter("q"))
        } finally { server.shutdown() }
    }
    @Test fun failsExplicitlyWithoutKeyOrOnProviderError() = runTest {
        val server = MockWebServer(); server.start()
        try {
            val search = BraveSearch(server.url("/web/search").toString())
            try { search.search("question", ""); fail("expected missing key") }
            catch (e: ProviderException) { assertFalse(e.retryable) }
            server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
            try { search.search("question", "key"); fail("expected failure") }
            catch (e: ProviderException) { assertEquals(401, e.statusCode); assertFalse(e.retryable) }
        } finally { server.shutdown() }
    }
    @Test fun doesNotFollowRedirectWithSecret() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/other")))
            try { BraveSearch(server.url("/web/search").toString()).search("x", "key"); fail("expected failure") }
            catch (e: ProviderException) { assertEquals(302, e.statusCode) }
            assertEquals(1, server.requestCount)
        } finally { server.shutdown() }
    }
}
