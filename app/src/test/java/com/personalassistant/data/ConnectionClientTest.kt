package com.personalassistant.data

import com.personalassistant.data.connections.ConnectionClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class ConnectionClientTest {
    @Test fun githubDeviceFlowUsesNoSecretAndCorrectlyHandlesSlowDown() = runTest {
        val server = MockWebServer(); server.start()
        try {
            val client = ConnectionClient(githubBase = server.url("/").toString())
            server.enqueue(MockResponse().setBody("""{"device_code":"private-code","user_code":"ABCD-EFGH","expires_in":900,"interval":5}"""))
            val code = client.beginGithub("client123")
            assertEquals("ABCD-EFGH", code.userCode)
            val begin = server.takeRequest()
            assertEquals("/login/device/code", begin.path)
            assertTrue(begin.body.readUtf8().contains("scope=read%3Auser"))
            server.enqueue(MockResponse().setBody("""{"error":"slow_down"}"""))
            assertEquals(ConnectionClient.PollResult.SlowDown, client.pollGithub("client123", code.code))
            val poll = server.takeRequest().body.readUtf8()
            assertTrue(poll.contains("device_code=private-code"))
            assertFalse(poll.contains("client_secret"))
            server.enqueue(MockResponse().setBody("""{"access_token":"token"}"""))
            assertEquals(ConnectionClient.PollResult.Authorized("token"), client.pollGithub("client123", code.code))
        } finally { server.shutdown() }
    }
    @Test fun googleReadsOnlyExplicitRangesAndRefusesRedirects() = runTest {
        val server = MockWebServer(); server.start()
        try {
            val client = ConnectionClient(googleApi = server.url("/").toString(), sheetsApi = server.url("/").toString())
            server.enqueue(MockResponse().setBody("""{"values":[["A","B"],["1","2"]]}"""))
            assertEquals("A\tB\n1\t2", client.sheetValues("test-token", "abcdefghij", "A1:B2"))
            val request = server.takeRequest()
            assertEquals("Bearer test-token", request.getHeader("Authorization"))
            assertEquals("/v4/spreadsheets/abcdefghij/values/A1:B2", request.path)
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/stolen")))
            try { client.driveFiles("secret", false); fail("expected refusal") } catch (_: IllegalStateException) { }
            assertEquals(2, server.requestCount)
        } finally { server.shutdown() }
    }
    @Test fun spreadsheetIdCannotBeAnArbitraryUrl() = runTest {
        try { ConnectionClient().sheetValues("token", "https://evil.example", "A1"); fail("expected validation") }
        catch (_: IllegalArgumentException) { }
    }
}
