package com.personalassistant.data

import com.personalassistant.data.agent.ThinkingMode
import com.personalassistant.data.api.ChatMessageDto
import com.personalassistant.data.api.ProviderException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ThinkingModeTest {
    private val messages = listOf(ChatMessageDto("system", "Rules"), ChatMessageDto("user", "Question"))
    @Test fun disabledDoesNotMakeDraftRequest() = runTest {
        var calls = 0
        assertEquals(messages, ThinkingMode.prepare(messages, false) { calls++; "draft" })
        assertEquals(0, calls)
    }
    @Test fun enabledMakesOneDraftAndAsksForFinalReview() = runTest {
        var calls = 0
        val prepared = ThinkingMode.prepare(messages, true) { input ->
            calls++; assertTrue(input.last().content.contains("provisional")); "A draft"
        }
        assertEquals(1, calls)
        assertEquals("A draft", prepared[prepared.lastIndex - 1].content)
        assertTrue(prepared.last().content.contains("Review"))
    }
    @Test fun emptyDraftFailsRatherThanPretendingToReview() = runTest {
        try { ThinkingMode.prepare(messages, true) { " " }; fail("expected error") }
        catch (e: ProviderException) { assertTrue(e.message.orEmpty().contains("empty")) }
    }
}
