package com.personalassistant.data.agent

import com.personalassistant.data.api.ChatMessageDto
import com.personalassistant.data.api.Provider
import com.personalassistant.data.api.ProviderClient
import dev.langchain4j.data.message.AiMessage
import dev.langchain4j.data.message.ChatMessage
import dev.langchain4j.data.message.SystemMessage
import dev.langchain4j.data.message.UserMessage
import dev.langchain4j.model.StreamingResponseHandler
import dev.langchain4j.model.chat.StreamingChatLanguageModel
import dev.langchain4j.model.output.Response
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

/** LangChain4j streaming model adapter. Keys stay in memory and are attached by ProviderClient. */
class ProviderStreamingModel(
    private val client: ProviderClient,
    private val provider: Provider,
    private val model: String,
    private val key: String,
    private val temperature: Double,
    private val scope: CoroutineScope
) : StreamingChatLanguageModel {
    private var job: Job? = null

    override fun generate(messages: List<ChatMessage>, handler: StreamingResponseHandler<AiMessage>) {
        job = scope.launch(Dispatchers.IO) {
            try {
                val request = messages.map { message ->
                    when (message) {
                        is SystemMessage -> ChatMessageDto("system", message.text())
                        is UserMessage -> ChatMessageDto("user", message.singleText())
                        is AiMessage -> ChatMessageDto("assistant", message.text())
                        else -> throw IllegalArgumentException("Unsupported chat message type")
                    }
                }
                val reply = StringBuilder()
                client.streamChat(provider, model, key, request, temperature).collect { token ->
                    reply.append(token)
                    handler.onNext(token)
                }
                handler.onComplete(Response.from(AiMessage.from(reply.toString())))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handler.onError(e)
            }
        }
    }
    fun cancel() { job?.cancel() }
}

/** Bridge the LangChain4j handler to cancellable, backpressured Kotlin streaming. */
fun langChainStream(
    client: ProviderClient, provider: Provider, model: String, key: String,
    messages: List<ChatMessageDto>, temperature: Double
): Flow<String> = callbackFlow {
    val langMessages = messages.map {
        when (it.role) {
            "system" -> SystemMessage.from(it.content)
            "assistant" -> AiMessage.from(it.content)
            else -> UserMessage.from(it.content)
        }
    }
    val adapter = ProviderStreamingModel(client, provider, model, key, temperature, this)
    adapter.generate(langMessages, object : StreamingResponseHandler<AiMessage> {
        override fun onNext(token: String) { trySendBlocking(token).getOrThrow() }
        override fun onComplete(response: Response<AiMessage>) { close() }
        override fun onError(error: Throwable) { close(error) }
    })
    awaitClose { adapter.cancel() }
}
