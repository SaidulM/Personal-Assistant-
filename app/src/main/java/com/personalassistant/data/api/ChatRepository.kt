package com.personalassistant.data.api

import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.memory.MemoryManager
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.data.prefs.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Coordinates providers, secure key storage, chat history and memory.
 * Key rotation: if one key is rejected (401/403) the next saved key for the
 * same provider is tried automatically.
 */
class ChatRepository(
    private val client: ProviderClient,
    private val keyStore: SecureKeyStore,
    private val prefs: AppPreferences,
    private val db: AppDatabase,
    private val memory: MemoryManager
) {

    val messages: Flow<List<MessageEntity>> = db.messageDao().all()

    fun configuredProviders(): List<Provider> =
        keyStore.configuredProviderIds()
            .mapNotNull { ProviderCatalog.byId(it) }
            .sortedBy { it.name }

    fun hasAnyProvider(): Boolean = keyStore.configuredProviderIds().isNotEmpty()

    suspend fun activeProvider(): Provider {
        val id = prefs.activeProviderId.first()
        val provider = ProviderCatalog.byId(id)
        return if (provider != null && keyStore.getKeys(provider.id).isNotEmpty()) {
            provider
        } else {
            configuredProviders().firstOrNull()
                ?: ProviderCatalog.byId(id)
                ?: ProviderCatalog.providers.first()
        }
    }

    suspend fun activeModel(provider: Provider): ModelInfo {
        val selected = prefs.selectedModel(provider.id)
        return if (selected == AppPreferences.AUTO) {
            provider.bestModel()
        } else {
            provider.modelById(selected) ?: provider.bestModel()
        }
    }

    /**
     * Sends a user message and returns the assistant's reply.
     * Persists both messages and updates the rolling memory summary.
     */
    suspend fun sendUserMessage(text: String): String {
        val provider = activeProvider()
        val model = activeModel(provider)
        val keys = keyStore.getKeys(provider.id)
        if (keys.isEmpty() && provider.requiresKey) {
            throw ProviderException("No API key saved for ${provider.name}. Add one in the Providers tab.")
        }

        db.messageDao().insert(MessageEntity(role = "user", content = text))

        val messages = memory.buildMessages()
        val temperature = prefs.temperature.first().toDouble()

        val reply = callWithKeyRotation(provider, model.id, keys, messages, temperature)

        db.messageDao().insert(MessageEntity(role = "assistant", content = reply))

        // Keep long-term memory fresh (best-effort; never blocks the reply).
        try {
            memory.maybeSummarize { prompt ->
                callWithKeyRotation(
                    provider, model.id, keys,
                    listOf(
                        com.personalassistant.data.api.ChatMessageDto("system", "You are a summarizer."),
                        com.personalassistant.data.api.ChatMessageDto("user", prompt)
                    ),
                    0.3
                )
            }
        } catch (_: Exception) {
            // Summarization is optional — ignore failures silently.
        }

        return reply
    }

    private suspend fun callWithKeyRotation(
        provider: Provider,
        modelId: String,
        keys: List<String>,
        messages: List<com.personalassistant.data.api.ChatMessageDto>,
        temperature: Double
    ): String {
        // Local providers (Ollama) need no key at all.
        val attempts: List<String> = if (keys.isEmpty()) listOf("") else keys
        var lastError: ProviderException? = null

        for (key in attempts) {
            try {
                return client.chat(provider, modelId, key, messages, temperature)
            } catch (e: ProviderException) {
                lastError = e
                // Only rotate keys on auth failures; other errors are final.
                if (e.statusCode != 401 && e.statusCode != 403) throw e
            }
        }
        throw lastError ?: ProviderException("All API keys were rejected for ${provider.name}.")
    }

    suspend fun clearChat() {
        db.messageDao().clear()
        db.memoryStateDao().save(com.personalassistant.data.db.MemoryStateEntity())
    }
}
