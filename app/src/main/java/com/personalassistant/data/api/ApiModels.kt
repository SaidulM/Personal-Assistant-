package com.personalassistant.data.api

// ---- OpenAI-compatible chat completions (OpenAI, Groq, Gemini, OpenRouter,
//      Together, Mistral, DeepSeek, xAI, Cohere, HuggingFace, Ollama) ----

data class ChatMessageDto(val role: String, val content: String)

data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val temperature: Double? = null,
    val max_tokens: Int? = null
)

data class StreamChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val temperature: Double? = null,
    val stream: Boolean = true
)

data class ChatCompletionResponse(val choices: List<ChoiceDto>? = null)

data class ChoiceDto(val message: MessageDto? = null)

data class MessageDto(val role: String? = null, val content: String? = null)

// ---- Anthropic Messages API ----

data class AnthropicRequest(
    val model: String,
    val max_tokens: Int,
    val messages: List<ChatMessageDto>,
    val system: String? = null,
    val temperature: Double? = null
)

data class AnthropicStreamRequest(
    val model: String,
    val max_tokens: Int,
    val messages: List<ChatMessageDto>,
    val system: String? = null,
    val temperature: Double? = null,
    val stream: Boolean = true
)

data class AnthropicResponse(val content: List<ContentBlockDto>? = null)

data class ContentBlockDto(val type: String? = null, val text: String? = null)

// ---- Models list (used for key validation + live model discovery) ----

data class ModelsResponse(val data: List<ModelDto>? = null)

data class ModelDto(val id: String? = null)

// ---- Error envelope ----

data class ApiErrorResponse(val error: ApiErrorDetail? = null)

data class ApiErrorDetail(val message: String? = null, val type: String? = null)

class ProviderException(
    message: String,
    val statusCode: Int? = null,
    val partialResponse: Boolean = false,
    val retryable: Boolean = true,
    val skipProvider: Boolean = false
) : Exception(message)
