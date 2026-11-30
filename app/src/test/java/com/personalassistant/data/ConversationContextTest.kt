package com.personalassistant.data

import com.personalassistant.data.agent.HistoryRetriever
import com.personalassistant.data.agent.TextBudget
import com.personalassistant.data.agent.SessionSnapshotMemory
import com.personalassistant.data.db.MessageEntity
import dev.langchain4j.data.message.SystemMessage
import dev.langchain4j.data.message.UserMessage
import dev.langchain4j.rag.query.Query
import org.junit.Assert.*
import org.junit.Test

class ConversationContextTest {
    @Test fun memoryKeepsUserMessagesAndOnlyOneSystemMessage() {
        val memory = SessionSnapshotMemory(42)
        memory.add(SystemMessage.from("old")); memory.add(UserMessage.from("hello"))
        memory.add(SystemMessage.from("new"))
        assertEquals(42L, memory.id())
        assertEquals(2, memory.messages().size)
        assertEquals("new", (memory.messages().last() as SystemMessage).text())
        memory.clear()
        assertTrue(memory.messages().isEmpty())
    }
    @Test fun retrievalFiltersRanksAndLimits() {
        val history = (1..6).map { MessageEntity(sessionId = 3, role = "user", content = "Bengali tea number $it") } +
            MessageEntity(sessionId = 3, role = "user", content = "unrelated")
        val results = HistoryRetriever(history).retrieve(Query.from("Bengali tea"))
        assertEquals(4, results.size)
        assertTrue(results.first().textSegment().text().contains("number 6"))
        assertTrue(HistoryRetriever(history).retrieve(Query.from("doesnotexist")).isEmpty())
    }

    @Test fun bengaliCombiningMarksAreRetainedForRetrieval() {
        val history = listOf(MessageEntity(sessionId = 4, role = "user", content = "আমি মিষ্টি রসগোল্লা পছন্দ করি"))
        val matches = HistoryRetriever(history).retrieve(Query.from("মিষ্টি পছন্দ"))
        assertEquals(1, matches.size)
        assertTrue(matches.first().textSegment().text().contains("রসগোল্লা"))
    }

    @Test fun longHistoryReturnsExcerptNearTheMatchingTerm() {
        val history = listOf(MessageEntity(sessionId = 5, role = "user", content = "x".repeat(2000) + " বিশেষতথ্য " + "y".repeat(1000)))
        val matches = HistoryRetriever(history).retrieve(Query.from("বিশেষতথ্য"))
        assertEquals(1, matches.size)
        assertTrue(matches.first().textSegment().text().contains("বিশেষতথ্য"))
        assertTrue(matches.first().textSegment().text().length <= 620)
    }

    @Test fun truncationDoesNotLeaveBrokenEmojiSurrogates() {
        val input = "1234😀" + "x".repeat(20) + "😀end"
        val clipped = TextBudget.clipMiddle(input, 5, 4, "...")
        assertFalse(clipped.anyIndexedBadSurrogate())
        assertFalse(TextBudget.window(input, 5, 7).anyIndexedBadSurrogate())
    }
    private fun String.anyIndexedBadSurrogate(): Boolean = indices.any { i ->
        (Character.isHighSurrogate(this[i]) && (i == lastIndex || !Character.isLowSurrogate(this[i + 1]))) ||
        (Character.isLowSurrogate(this[i]) && (i == 0 || !Character.isHighSurrogate(this[i - 1])))
    }

    @Test fun matchedConversationIncludesAdjacentAnswer() {
        val history = listOf(
            MessageEntity(sessionId = 5, role = "user", content = "What is my favorite tea?"),
            MessageEntity(sessionId = 5, role = "assistant", content = "Your favorite is Darjeeling.")
        )
        val result = HistoryRetriever(history).retrieve(Query.from("favorite tea"))
        assertTrue(result.first().textSegment().text().contains("Darjeeling"))
    }
}
