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
        val terms = query.text().lowercase().split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }.distinct().take(32)
        return history.mapIndexed { index, message ->
            val normalized = message.content.lowercase()
            Triple(index, message, terms.count { normalized.contains(it) })
        }.filter { it.third > 0 }
            .sortedWith(compareByDescending<Triple<Int, MessageEntity, Int>> { it.third }.thenByDescending { it.first })
            .take(4)
            .map { (_, msg, _) -> Content.from("${msg.role}: ${msg.content.take(600)}") }
    }
}

fun MessageEntity.toLangChainMessage(): ChatMessage = when (role) {
    "assistant" -> AiMessage.from(content)
    else -> UserMessage.from(content)
}
