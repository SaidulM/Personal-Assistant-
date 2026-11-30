package com.personalassistant.data.api

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Talks to provider HTTP APIs. API keys are attached here at request time only —
 * they are never written to disk in plain text, never logged, and never baked
 * into the app. Release builds strip all Log calls via ProGuard.
 *
 * Supports both plain and **streaming** (SSE) chat completions so replies
 * appear token-by-token, and a lenient key check that falls back to a tiny
 * chat request when a provider has no /models endpoint.
 */
class ProviderClient {

    private val gson = Gson()
    private val jsonMedia = "application/json".toMediaType()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "PersonalAssistant/1.0")
                    .build()
            )
        }
        .build()

    // -----------------------------------------------------------------------
    // Key validation
    // -----------------------------------------------------------------------

    /**
     * Validates an API key. First tries GET /models; if the provider does not
     * expose it (404/405), falls back to a minimal chat completion so valid
     * keys are not rejected just because /models is missing.
     */
    suspend fun validateKey(provider: Provider, apiKey: String): Boolean =
        withContext(Dispatchers.IO) {
            val modelsOk = try {
                // OpenRouter's /models is public, so it cannot validate a key.
                val url = provider.baseUrl.trimEnd('/') + if (provider.id == "openrouter") "/auth/key" else "/models"
                val builder = Request.Builder().url(url).get()
                applyAuth(builder, provider, apiKey)
                http.newCall(builder.build()).execute().use { response ->
                    when {
                        response.isSuccessful -> true
                        response.code == 401 || response.code == 403 -> false
                        // No /models endpoint — fall through to chat test.
                        response.code == 404 || response.code == 405 -> null
                        else -> null
                    }
                }
            } catch (_: Exception) {
                null
            }
            when (modelsOk) {
                true -> true
                false -> false
                null -> chatTest(provider, apiKey)
            }
        }

    /** Tiny chat request used only to prove a key works. */
    private fun chatTest(provider: Provider, apiKey: String): Boolean {
        return try {
            val model = provider.defaultModel().id
            if (provider.authStyle == AuthStyle.ANTHROPIC) {
                val url = provider.baseUrl.trimEnd('/') + "/messages"
                val body = gson.toJson(
                    AnthropicRequest(
                        model = model, max_tokens = 1,
                        messages = listOf(ChatMessageDto("user", "hi"))
                    )
                ).toRequestBody(jsonMedia)
                val builder = Request.Builder().url(url).post(body)
                applyAuth(builder, provider, apiKey)
                http.newCall(builder.build()).execute().use { it.isSuccessful }
            } else {
                val url = provider.baseUrl.trimEnd('/') + "/chat/completions"
                val body = gson.toJson(
                    ChatCompletionRequest(
                        model = model, max_tokens = 1,
                        messages = listOf(ChatMessageDto("user", "hi"))
                    )
                ).toRequestBody(jsonMedia)
                val builder = Request.Builder().url(url).post(body)
                applyAuth(builder, provider, apiKey)
                http.newCall(builder.build()).execute().use { it.isSuccessful }
            }
        } catch (_: Exception) {
            false
        }
    }

    /** An empty success is distinct from a failed request; never invent models. */
    suspend fun discoverModelIds(provider: Provider, apiKey: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            try {
                val ids = mutableListOf<String>()
                var after: String? = null
                var pages = 0
                do {
                    val url = (provider.baseUrl.trimEnd('/') + "/models").toHttpUrl().newBuilder()
                        .apply { if (after != null) addQueryParameter("after_id", after) }.build()
                    val builder = Request.Builder().url(url).get()
                    applyAuth(builder, provider, apiKey)
                    var hasMore = false
                    var next: String? = null
                    http.newCall(builder.build()).execute().use { response ->
                        if (!response.isSuccessful) return@withContext Result.failure(
                            ProviderException("Could not fetch models for ${provider.name} (HTTP ${response.code}).", response.code))
                        val obj = gson.fromJson(response.body?.string().orEmpty(), JsonObject::class.java)
                        val data = obj?.getAsJsonArray("data")
                            ?: return@withContext Result.failure(ProviderException("Provider model list has an unsupported format."))
                        data.forEach { entry ->
                            val id = entry.asJsonObject.get("id")?.takeIf { !it.isJsonNull }?.asString
                            if (!id.isNullOrBlank()) ids.add(id)
                        }
                        hasMore = obj.get("has_more")?.takeIf { !it.isJsonNull }?.asBoolean == true
                        next = obj.get("last_id")?.takeIf { !it.isJsonNull }?.asString
                    }
                    pages++
                    if (hasMore && (next.isNullOrBlank() || next == after || pages >= 100)) {
                        return@withContext Result.failure(ProviderException("Model list pagination was incomplete. Try refreshing."))
                    }
                    after = if (hasMore) next else null
                } while (after != null)
                Result.success(ids.distinct())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.failure(ProviderException("Could not fetch models. Check internet and provider access."))
            }
        }

    suspend fun fetchModelIds(provider: Provider, apiKey: String): List<String> =
        discoverModelIds(provider, apiKey).getOrDefault(emptyList())

    // -----------------------------------------------------------------------
    // Plain (non-streaming) chat
    // -----------------------------------------------------------------------

    suspend fun chat(
        provider: Provider,
        model: String,
        apiKey: String,
        messages: List<ChatMessageDto>,
        temperature: Double
    ): String = withContext(Dispatchers.IO) {
        if (provider.authStyle == AuthStyle.ANTHROPIC) {
            anthropicChat(provider, model, apiKey, messages, temperature)
        } else {
            openAiChat(provider, model, apiKey, messages, temperature)
        }
    }

    private fun openAiChat(
        provider: Provider,
        model: String,
        apiKey: String,
        messages: List<ChatMessageDto>,
        temperature: Double
    ): String {
        val url = provider.baseUrl.trimEnd('/') + "/chat/completions"
        val requestBody = gson.toJson(
            ChatCompletionRequest(model = model, messages = messages, temperature = compatibleTemperature(provider, model, temperature))
        ).toRequestBody(jsonMedia)

        val builder = Request.Builder().url(url).post(requestBody)
        applyAuth(builder, provider, apiKey)

        http.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw parseError(response.code, body)
            val parsed = gson.fromJson(body, ChatCompletionResponse::class.java)
            return parsed.choices?.firstOrNull()?.message?.content
                ?: throw ProviderException("The model returned an empty reply. Try another model.")
        }
    }

    private fun anthropicChat(
        provider: Provider,
        model: String,
        apiKey: String,
        messages: List<ChatMessageDto>,
        temperature: Double
    ): String {
        val system = messages.firstOrNull { it.role == "system" }?.content
        val convo = messages.filter { it.role != "system" }
        val url = provider.baseUrl.trimEnd('/') + "/messages"
        val requestBody = gson.toJson(
            AnthropicRequest(
                model = model,
                max_tokens = 2048,
                messages = convo,
                system = system,
                temperature = compatibleTemperature(provider, model, temperature)
            )
        ).toRequestBody(jsonMedia)

        val builder = Request.Builder().url(url).post(requestBody)
        applyAuth(builder, provider, apiKey)

        http.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw parseError(response.code, body)
            val parsed = gson.fromJson(body, AnthropicResponse::class.java)
            return parsed.content?.firstOrNull { it.type == "text" }?.text
                ?: throw ProviderException("The model returned an empty reply. Try another model.")
        }
    }

    // -----------------------------------------------------------------------
    // Streaming chat (SSE) — tokens are emitted as they arrive.
    // -----------------------------------------------------------------------

    /**
     * Streams the assistant reply token-by-token. The flow emits text chunks;
     * on completion it closes. Throws [ProviderException] on HTTP errors.
     */
    fun streamChat(
        provider: Provider,
        model: String,
        apiKey: String,
        messages: List<ChatMessageDto>,
        temperature: Double
    ): Flow<String> = callbackFlow {
        val call = if (provider.authStyle == AuthStyle.ANTHROPIC) {
            anthropicStreamCall(provider, model, apiKey, messages, temperature)
        } else {
            openAiStreamCall(provider, model, apiKey, messages, temperature)
        }

        val readerJob = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    val body = response.body
                    if (!response.isSuccessful || body == null) {
                        close(parseError(response.code, body?.string().orEmpty()))
                        return@launch
                    }
                    val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                    var line: String?
                    var receivedText = false
                    var completed = false
                    while (reader.readLine().also { line = it } != null) {
                        val l = line!!.trim()
                        if (!l.startsWith("data:")) continue
                        val data = l.removePrefix("data:").trim()
                        if (data == "[DONE]") { completed = true; break }
                        val event = try { gson.fromJson(data, JsonObject::class.java) } catch (_: Exception) { null }
                        if (event?.has("error") == true || event?.get("type")?.asString == "error") {
                            throw ProviderException("The provider returned a streaming error. Check the model and account access.")
                        }
                        if (provider.authStyle == AuthStyle.ANTHROPIC && event?.get("type")?.asString == "message_stop") completed = true
                        val choice = event?.get("choices")?.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                        val finishReason = choice?.get("finish_reason")?.takeIf { !it.isJsonNull }?.asString
                        if (finishReason != null) completed = true
                        val chunk = if (provider.authStyle == AuthStyle.ANTHROPIC) {
                            parseAnthropicChunk(data)
                        } else {
                            parseOpenAiChunk(data)
                        }
                        if (chunk.isNotEmpty()) { receivedText = true; send(chunk) }
                        val anthropicStop = if (provider.authStyle == AuthStyle.ANTHROPIC && event?.get("type")?.asString == "message_delta")
                            event.getAsJsonObject("delta")?.get("stop_reason")?.takeIf { !it.isJsonNull }?.asString else null
                        if (finishReason == "length" || anthropicStop == "max_tokens") throw ProviderException("The provider reached its output limit; the reply is incomplete.", partialResponse = receivedText, retryable = false)
                        if (finishReason == "content_filter") throw ProviderException("The provider filtered this response.", partialResponse = receivedText, retryable = false)
                    }
                    if (receivedText && !completed) throw ProviderException("The response was interrupted before completion.", partialResponse = true)
                }
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ProviderException) close(e)
                else close(ProviderException("Connection failed. Check your internet and try again."))
            }
        }
        awaitClose { call.cancel(); readerJob.cancel() }
    }

    /** Some newer reasoning models reject sampling parameters. */
    private fun compatibleTemperature(provider: Provider, model: String, value: Double): Double? {
        val openAiModel = if (provider.id == "openai") model else if (provider.id == "openrouter" && model.startsWith("openai/")) model.removePrefix("openai/") else ""
        val claudeModel = if (provider.id == "anthropic") model else if (provider.id == "openrouter" && model.startsWith("anthropic/")) model.removePrefix("anthropic/") else ""
        if (openAiModel.startsWith("gpt-5") || openAiModel.startsWith("gpt-6") || openAiModel.startsWith("o1") || openAiModel.startsWith("o3") || openAiModel.startsWith("o4")) return null
        if (Regex("^claude-(opus|sonnet|haiku)-5").containsMatchIn(claudeModel)) return null
        return value
    }

    private fun openAiStreamCall(
        provider: Provider,
        model: String,
        apiKey: String,
        messages: List<ChatMessageDto>,
        temperature: Double
    ): okhttp3.Call {
        val url = provider.baseUrl.trimEnd('/') + "/chat/completions"
        val requestBody = gson.toJson(
            StreamChatCompletionRequest(
                model = model, messages = messages,
                temperature = compatibleTemperature(provider, model, temperature), stream = true
            )
        ).toRequestBody(jsonMedia)
        val builder = Request.Builder().url(url).post(requestBody)
        applyAuth(builder, provider, apiKey)
        return http.newCall(builder.build())
    }

    private fun anthropicStreamCall(
        provider: Provider,
        model: String,
        apiKey: String,
        messages: List<ChatMessageDto>,
        temperature: Double
    ): okhttp3.Call {
        val system = messages.firstOrNull { it.role == "system" }?.content
        val convo = messages.filter { it.role != "system" }
        val url = provider.baseUrl.trimEnd('/') + "/messages"
        val requestBody = gson.toJson(
            AnthropicStreamRequest(
                model = model, max_tokens = 2048,
                messages = convo, system = system,
                temperature = compatibleTemperature(provider, model, temperature), stream = true
            )
        ).toRequestBody(jsonMedia)
        val builder = Request.Builder().url(url).post(requestBody)
        applyAuth(builder, provider, apiKey)
        return http.newCall(builder.build())
    }

    private fun parseOpenAiChunk(data: String): String {
        return try {
            val obj = gson.fromJson(data, JsonObject::class.java)
            obj.getAsJsonArray("choices")
                ?.firstOrNull()
                ?.asJsonObject
                ?.getAsJsonObject("delta")
                ?.get("content")
                ?.takeIf { !it.isJsonNull }
                ?.asString ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseAnthropicChunk(data: String): String {
        return try {
            val obj = gson.fromJson(data, JsonObject::class.java)
            if (obj.get("type")?.asString != "content_block_delta") return ""
            obj.getAsJsonObject("delta")?.get("text")?.asString ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    // -----------------------------------------------------------------------

    private fun applyAuth(builder: Request.Builder, provider: Provider, apiKey: String) {
        when (provider.authStyle) {
            AuthStyle.BEARER -> if (apiKey.isNotBlank()) {
                builder.header("Authorization", "Bearer $apiKey")
            }
            AuthStyle.ANTHROPIC -> {
                builder.header("x-api-key", apiKey)
                builder.header("anthropic-version", "2023-06-01")
            }
            AuthStyle.NONE -> Unit
        }
    }

    private fun parseError(code: Int, body: String): ProviderException {
        val detail = try {
            gson.fromJson(body, ApiErrorResponse::class.java)?.error?.message
        } catch (_: Exception) {
            null
        }
        val friendly = when (code) {
            401, 403 -> "Invalid or expired API key."
            404 -> "Model or endpoint not found. Open Settings → Providers, refresh the model list and select an available model for this provider."
            429 -> "Rate limit reached. Wait a moment or use another key."
            500, 502, 503, 504 -> "The provider's server is having trouble. Try again shortly."
            else -> detail ?: "Request failed (HTTP $code)."
        }
        return ProviderException(friendly, code)
    }
}
