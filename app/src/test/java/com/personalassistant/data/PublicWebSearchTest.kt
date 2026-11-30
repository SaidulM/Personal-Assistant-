package com.personalassistant.data

import com.personalassistant.data.search.PublicWebSearch
import com.personalassistant.data.search.SearchIntent
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class PublicWebSearchTest {
    @Test fun parsesPublicResultsWithoutFollowingLinks() {
        val html = """<div class="result"><a class="result__a" href="https://duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fnews">Title</a><div class="result__snippet">Snippet</div></div>"""
        val results = PublicWebSearch.parse("duckduckgo", html, "https://html.duckduckgo.com/html/")
        assertEquals("https://example.org/news", results.single().url)
        assertEquals("Snippet", results.single().snippet)
        assertTrue(PublicWebSearch.parse("duckduckgo", """<div class="result"><a class="result__a" href="http://example.org/">unsafe</a></div>""", "https://duckduckgo.com").isEmpty())
    }
    @Test fun parsesGoogleAndBraveFormats() {
        val google = """<div class="g"><a href="https://example.org/g"><h3>Google result</h3></a><div class="VwiC3b">Google snippet</div></div>"""
        val brave = """<div class="snippet"><a href="https://example.org/b"><h3>Brave result</h3></a><div class="description">Brave snippet</div></div>"""
        assertEquals("Google snippet", PublicWebSearch.parse("google", google, "https://google.com").single().snippet)
        assertEquals("Brave snippet", PublicWebSearch.parse("brave", brave, "https://search.brave.com").single().snippet)
    }
    @Test fun fallsBackToNextPublicEngineWithoutCredentials() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429))
            server.enqueue(MockResponse().setBody("""<div class="snippet"><a href="https://example.org/b"><h3>Result</h3></a><div class="description">Snippet</div></div>"""))
            val urls = mapOf("duckduckgo" to server.url("/ddg").toString(), "brave" to server.url("/brave").toString())
            val result = PublicWebSearch(urls).search("আজকের খবর", "duckduckgo")
            assertEquals("Result", result.single().title)
            assertNull(server.takeRequest().getHeader("X-Subscription-Token"))
            assertEquals("/brave", server.takeRequest().requestUrl?.encodedPath)
        } finally { server.shutdown() }
    }
    @Test fun recognizesSearchRequestsButNotOrdinaryConversation() {
        assertTrue(SearchIntent.requested("আজকের খবর খুঁজে দেখো"))
        assertTrue(SearchIntent.requested("search for current weather"))
        assertFalse(SearchIntent.requested("আমার নাম রিনা"))
    }
}
