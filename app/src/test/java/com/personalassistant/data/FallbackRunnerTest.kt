package com.personalassistant.data

import com.personalassistant.data.agent.FallbackRunner
import com.personalassistant.data.api.ProviderException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class FallbackRunnerTest {
    @Test fun rotatesKeysAndPromotesOnlyAfterThreeFailures() = runTest {
        val calls = mutableListOf<String>()
        val promotions = mutableListOf<String>()
        val result = FallbackRunner().run(listOf("a", "b"),
            { if (it == "a") listOf("a1", "a2") else listOf("b1") },
            { promotions.add(it) }) { provider, key ->
            calls.add("$provider:$key")
            if (provider == "a") throw ProviderException("fail", 429)
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(listOf("a:a1", "a:a2", "a:a1", "b:b1"), calls)
        assertEquals(listOf("b"), promotions)
    }
    @Test fun resumesFromSavedKeyOffset() = runTest {
        var offset = 0
        val calls = mutableListOf<String>()
        repeat(2) {
            try {
                FallbackRunner().run(listOf("a"), { listOf("1", "2", "3", "4") }, {},
                    startAt = { offset }, onKeyFailure = { _, next -> offset = next }) { _, key ->
                    calls.add(key); throw ProviderException("failed")
                }
            } catch (_: ProviderException) { }
        }
        assertEquals(listOf("1", "2", "3", "4", "1", "2"), calls)
    }
    @Test fun partialStreamNeverRetries() = runTest {
        var count = 0
        try {
            FallbackRunner().run(listOf("a", "b"), { listOf("key") }, {}) { _, _ ->
                count++
                throw ProviderException("partial", partialResponse = true)
            }
            fail("expected error")
        } catch (e: ProviderException) { assertTrue(e.partialResponse) }
        assertEquals(1, count)
    }
    @Test fun eachProviderCanFailOverAndMissingProvidersAreSkipped() = runTest {
        val promoted = mutableListOf<String>()
        val calls = mutableListOf<String>()
        val result = FallbackRunner().run(listOf("a", "missing", "b", "c"),
            { if (it == "missing") emptyList() else listOf("key") },
            { promoted.add(it) }) { id, _ ->
            calls.add(id)
            if (id != "c") throw ProviderException("failure")
            "success"
        }
        assertEquals("success", result)
        assertEquals(listOf("a", "a", "a", "b", "b", "b", "c"), calls)
        assertEquals(listOf("c"), promoted)
    }

    @Test fun nonRetryableErrorDoesNotFailOver() = runTest {
        var attempts = 0
        try {
            FallbackRunner().run(listOf("a", "b"), { listOf("key") }, {}) { _, _ ->
                attempts++
                throw ProviderException("filtered", retryable = false)
            }
            fail("expected error")
        } catch (e: ProviderException) { assertFalse(e.retryable) }
        assertEquals(1, attempts)
    }

    @Test fun unavailableAutoModelSkipsProviderButPromotesOnlySuccessfulFallback() = runTest {
        val calls = mutableListOf<String>()
        val promoted = mutableListOf<String>()
        val result = FallbackRunner().run(listOf("a", "b"), { listOf("key") }, { promoted.add(it) }) { id, _ ->
            calls.add(id)
            if (id == "a") throw ProviderException("no suitable model", retryable = false, skipProvider = true)
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(listOf("a", "b"), calls)
        assertEquals(listOf("b"), promoted)
    }
}
