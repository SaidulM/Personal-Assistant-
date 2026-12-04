package com.personalassistant.data.agent

import com.personalassistant.data.api.ChatMessageDto
import com.personalassistant.data.api.ProviderException

/** A visible-output-free draft followed by a streamed revision; not a native reasoning mode. */
object ThinkingMode {
    suspend fun prepare(messages: List<ChatMessageDto>, enabled: Boolean, draft: suspend (List<ChatMessageDto>) -> String): List<ChatMessageDto> {
        if (!enabled) return messages
        val planning = messages + ChatMessageDto("user", "Create a concise provisional answer to my request, noting uncertainties. Do not reveal private chain-of-thought.")
        val preliminary = draft(planning).trim()
        if (preliminary.isEmpty()) throw ProviderException("Thinking draft was empty. Try again or turn Think off.")
        return messages + ChatMessageDto("assistant", preliminary.take(8000)) +
            ChatMessageDto("user", "Review the provisional answer for errors, missing details, and unsupported claims. Give the final answer to my original request without exposing private reasoning.")
    }
}
