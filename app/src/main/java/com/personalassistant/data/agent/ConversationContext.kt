package com.personalassistant.data.agent

import com.personalassistant.data.db.MessageEntity
import dev.langchain4j.data.message.AiMessage
import dev.langchain4j.data.message.ChatMessage
import dev.langchain4j.data.message.SystemMessage
import dev.langchain4j.data.message.UserMessage
import dev.langchain4j.memory.ChatMemory
import dev.langchain4j.rag.content.Content
import dev.langchain4j.rag.content.retriever.ContentRetriever
import dev.langchain4j.rag.query.Query
import java.text.Normalizer

/** Request-scoped LangChain4j memory. Room remains the authoritative full archive. */
class SessionSnapshotMemory(private val sessionId: Long) : ChatMemory {
    private val items = mutableListOf<ChatMessage>()
    override fun id(): Any = sessionId
    override fun add(message: ChatMessage) {
        if (message is SystemMessage) items.removeAll { it is SystemMessage }
        items.add(message)
    }
    override fun messages(): List<ChatMessage> = items.toList()
    override fun clear() = items.clear()
}

/** Local lexical retriever, scoped to the active session; no embeddings/network needed. */
class HistoryRetriever(private val history: List<MessageEntity>) : ContentRetriever {
    override fun retrieve(query: Query): List<Content> {
        fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase()
        // Bengali and other scripts use combining marks; dropping them breaks matching.
        val terms = normalize(query.text()).split(Regex("[^\\p{L}\\p{M}\\p{N}]+"))
            .filter { it.length >= 2 }.distinct().take(32)
        return history.mapIndexed { index, message ->
            val normalized = normalize(message.content)
            Triple(index, message, terms.count { normalized.contains(it) })
        }.filter { it.third > 0 }
            .sortedWith(compareByDescending<Triple<Int, MessageEntity, Int>> { it.third }.thenByDescending { it.first })
            .take(4)
            .map { (index, msg, _) ->
                val normalized = normalize(msg.content)
                val match = terms.sortedByDescending { it.length }.map { normalized.indexOf(it) }.firstOrNull { it >= 0 } ?: 0
                val start = (match - 150).coerceIn(0, msg.content.length)
                val excerpt = TextBudget.window(msg.content, start, 600)
                // Preserve a short adjacent turn where possible: the match alone may be an
                // ambiguous answer such as "yes" or lack the answer to an earlier question.
                val neighbor = when {
                    msg.role == "user" && history.getOrNull(index + 1)?.role == "assistant" -> history[index + 1]
                    msg.role == "assistant" && history.getOrNull(index - 1)?.role == "user" -> history[index - 1]
                    else -> null
                }
                val adjacent = neighbor?.let { "\n${it.role}: ${TextBudget.window(it.content, 0, 220)}" }.orEmpty()
                Content.from("${msg.role}: $excerpt$adjacent")
            }
    }
}

fun MessageEntity.toLangChainMessage(): ChatMessage = when (role) {
    "assistant" -> AiMessage.from(content)
    else -> UserMessage.from(content)
}
