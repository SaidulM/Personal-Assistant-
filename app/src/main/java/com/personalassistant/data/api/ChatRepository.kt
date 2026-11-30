package com.personalassistant.data.api

import com.personalassistant.data.agent.FallbackRunner
import com.personalassistant.data.agent.ThinkingMode
import com.personalassistant.data.agent.TurnGate
import com.personalassistant.data.agent.langChainStream
import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.db.ChatSessionEntity
import com.personalassistant.data.db.ChatStore
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.memory.MemoryManager
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.data.prefs.SecureKeyStore
import com.personalassistant.data.translate.Translator
import com.personalassistant.data.search.PublicWebSearch
import com.personalassistant.data.search.SearchIntent
import com.personalassistant.data.search.SearchGrounding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Coordinates providers, secure key storage, chat sessions, memory and the
 * Bengali <-> English translation pipeline.
 *
 * Translation pipeline (when enabled and the chat language is Bengali):
 *   user (bn) -> translate to English -> AI reasons/replies in English ->
 *   translate reply back to Bengali for display.
 * This is faster and more reliable because most models reason best in English.
 * If translation is unavailable, the original text is used.
 */
class ChatRepository(
    private val client: ProviderClient,
    private val keyStore: SecureKeyStore,
    private val prefs: AppPreferences,
    private val db: AppDatabase,
    private val memory: MemoryManager,
    private val translator: Translator,
    private val webSearch: PublicWebSearch
) {

    // Serialize background summary writes to avoid overlapping refreshes.
    private val memoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val summaryMutex = Mutex()
    private val chatStore = ChatStore(db)
    private val turnGate = TurnGate()

    // -----------------------------------------------------------------------
    // Sessions / history
    // -----------------------------------------------------------------------

    val sessions: Flow<List<ChatSessionEntity>> = db.chatSessionDao().all()

    fun messagesFor(sessionId: Long): Flow<List<MessageEntity>> =
        db.messageDao().forSession(sessionId)

    suspend fun createSession(): Long {
        val provider = activeProvider()
        val model = activeModel(provider)
        return db.chatSessionDao().insert(
            ChatSessionEntity(
                providerId = provider.id,
                modelId = model.id
            )
        )
    }

    suspend fun deleteSession(sessionId: Long) {
        chatStore.deleteSession(sessionId)
    }

    suspend fun renameSession(sessionId: Long, title: String) {
        db.chatSessionDao().setTitle(sessionId, title.trim().take(60))
    }

    // -----------------------------------------------------------------------
    // Providers / models
    // -----------------------------------------------------------------------

    fun configuredProviders(): List<Provider> =
        keyStore.configuredProviderIds()
            .mapNotNull { ProviderCatalog.byId(it) }
            .sortedBy { it.name }

    fun hasAnyProvider(): Boolean = keyStore.configuredProviderIds().isNotEmpty()

    suspend fun activeProvider(): Provider {
        val id = prefs.activeProviderId.first()
        val provider = ProviderCatalog.byId(id)
        return if (provider != null && (!provider.requiresKey || keyStore.getKeys(provider.id).isNotEmpty())) {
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
            // No explicit choice -> best FREE model (falls back to best overall).
            val discovered = prefs.discoveredAutoModel(provider.id)
            if (discovered.isNullOrBlank() || discovered == AutoModelResolver.NO_KNOWN_MODEL) {
                if (prefs.paidAutoEnabled(provider.id)) provider.bestModel() else provider.bestFreeModel() ?: provider.bestModel()
            }
            else provider.modelById(discovered) ?: ModelInfo(discovered, discovered, isFree = discovered.endsWith(":free"))
        } else {
            provider.modelById(selected) ?: ModelInfo(selected, selected, isFree = false)
        }
    }

    // -----------------------------------------------------------------------
    // Sending messages (streaming)
    // -----------------------------------------------------------------------

    /**
     * Sends a user message and streams the reply token-by-token via [onToken].
     * Returns the full reply text. Persists both messages and updates memory.
     */
    suspend fun sendUserMessage(
        sessionId: Long,
        text: String,
        thinking: Boolean = false,
        search: Boolean = false,
        onToken: (String) -> Unit
    ): String = turnGate.run {
        sendUserMessageLocked(sessionId, text, thinking, search, onToken)
    }

    private suspend fun sendUserMessageLocked(
        sessionId: Long, text: String, thinking: Boolean, search: Boolean, onToken: (String) -> Unit
    ): String {
        val provider = activeProvider()
        val model = activeModel(provider)
        // 1) Persist the user's message (original language).
        val userMessageId = chatStore.appendIfSessionExists(MessageEntity(sessionId = sessionId, role = "user", content = text))
            ?: throw ProviderException("This chat no longer exists. Open another chat and try again.")

        // Auto-title the session from the first message.
        val session = db.chatSessionDao().get(sessionId)
        if (session != null && session.title == "New chat") {
            db.chatSessionDao().setTitle(sessionId, text.take(40))
        }

        // Search receives only the question, not attached files or history.
        // The user message is saved first so a failed search doesn't erase it.
        val searchQuery = text.substringBefore("\n\n[Attached text file:").take(400)
        val shouldSearch = search || (prefs.autoSearch.first() && SearchIntent.requested(searchQuery))
        val results = if (shouldSearch) webSearch.search(searchQuery, prefs.searchEngine.first()) else emptyList()

        // 2) Build the context (memory + recent chunks).
        val messages = memory.buildMessages(sessionId)
        val temperature = prefs.temperature.first().toDouble()

        // 3) Translation pipeline: bn -> en for the AI.
        val chatLang = prefs.chatLanguage.first()
        val translationOn = prefs.translationEnabled.first()
        val userIsBengali = chatLang == "bn" ||
            (chatLang == "auto" && translator.containsBengali(text))
        val sendInEnglish = translationOn && userIsBengali

        val aiMessages = if (sendInEnglish) {
            val translated = translator.translate(text, "bn", "en")
            // Replace the last user message with the English version.
            messages.dropLast(1) + ChatMessageDto("user", translated)
        } else {
            messages
        }

        // This is a prompt preference, not a guarantee of provider reasoning mode.
        val thinkingMessages = if (thinking && aiMessages.firstOrNull()?.role == "system") {
            listOf(aiMessages.first().copy(content = aiMessages.first().content +
                "\nFor this request, reason carefully and check your answer. Give a concise answer without exposing private chain-of-thought.")) + aiMessages.drop(1)
        } else aiMessages
        val requestMessages = SearchGrounding.apply(thinkingMessages, results)

        // 4) Stream the reply (with key rotation on auth failures).
        var usedProvider = provider
        var usedModel = model
        val order = (listOf(provider.id) + prefs.fallbackOrder.first()).distinct()
        val streamed = StringBuilder()
        val englishReply = try { FallbackRunner().run(
            providers = order,
            keysFor = { id ->
                val candidate = ProviderCatalog.byId(id)
                if (candidate == null) emptyList() else if (!candidate.requiresKey) listOf("") else keyStore.getKeys(id)
            },
            onPromote = { id -> prefs.setActiveProvider(id) },
            startAt = { id -> prefs.fallbackKeyOffset(id) },
            onKeyFailure = { id, next -> prefs.setFallbackKeyOffset(id, next) }
        ) { providerId, key ->
            val candidate = ProviderCatalog.byId(providerId)
                ?: throw ProviderException("Provider is not available.")
            val selection = prefs.selectedModel(providerId)
            if (selection == AppPreferences.AUTO && prefs.discoveredAutoModel(providerId) == null) {
                // Do not guess a possibly stale or billable catalog ID on discovery failure.
                val ids = client.discoverModelIds(candidate, if (candidate.requiresKey) key else "")
                    .getOrElse { throw ProviderException("Could not discover models for ${candidate.name}. Refresh in Providers or select a model manually.") }
                if (ids.isEmpty()) throw ProviderException("${candidate.name} returned no models. Refresh or select a model manually.", retryable = false, skipProvider = true)
                val paid = prefs.paidAutoEnabled(providerId)
                prefs.setDiscoveredAutoModel(providerId, AutoModelResolver.resolve(candidate, ids, paid), paid)
            }
            val resolvedModelId = if (selection == AppPreferences.AUTO) {
                val autoId = prefs.discoveredAutoModel(providerId)
                val paid = prefs.paidAutoEnabled(providerId)
                if (autoId == null || autoId == AutoModelResolver.NO_KNOWN_MODEL || (!paid && !AutoModelResolver.isKnownFree(candidate, autoId))) {
                    throw ProviderException("No known model for this Auto mode on ${candidate.name}. Open Providers, refresh models and select one manually.", retryable = false, skipProvider = true)
                }
                autoId
            } else selection
            val candidateModel = candidate.modelById(resolvedModelId)
                ?: ModelInfo(resolvedModelId, resolvedModelId, isFree = AutoModelResolver.isKnownFree(candidate, resolvedModelId))
            val reply = try {
                val finalMessages = ThinkingMode.prepare(requestMessages, thinking) { planning ->
                    try { client.chat(candidate, candidateModel.id, key, planning, temperature) }
                    catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                    catch (error: ProviderException) { throw error }
                    catch (_: Exception) { throw ProviderException("Thinking request failed. Check your connection.") }
                }
                streamWithKeyRotation(candidate, candidateModel.id, listOf(key), finalMessages, temperature) { token ->
                    streamed.append(token)
                    onToken(token)
                }
            } catch (e: ProviderException) {
                throw ProviderException("${candidate.name} / ${candidateModel.id}: ${e.message}", e.statusCode, e.partialResponse, e.retryable)
            }
            usedProvider = candidate
            usedModel = candidateModel
            reply
        } } catch (e: ProviderException) {
            if (e.partialResponse && streamed.isNotEmpty()) {
                chatStore.appendIfSessionExists(MessageEntity(sessionId = sessionId, role = "assistant",
                    content = streamed.toString() + "\n\n[Response interrupted or incomplete.]"), userMessageId)
            }
            throw e
        }

        // 5) Translate the reply back for display (bn).
        val translatedReply = if (sendInEnglish) {
            translator.translate(englishReply, "en", "bn")
        } else {
            englishReply
        }

        val displayReply = SearchGrounding.appendSources(translatedReply, results)

        // 6) Persist the assistant reply (display language).
        if (chatStore.appendIfSessionExists(MessageEntity(sessionId = sessionId, role = "assistant", content = displayReply), userMessageId) == null) {
            throw ProviderException("This chat was cleared or deleted before the reply finished.", partialResponse = true)
        }

        // Return the visible answer without waiting for summary API calls.
        // If the process stops, the untouched history can be summarized later.
        memoryScope.launch {
            summaryMutex.withLock {
                try {
                    if (db.chatSessionDao().get(sessionId) == null) return@withLock
                    val before = db.memoryStateDao().get(sessionId)?.summarizedCount ?: 0
                    memory.maybeSummarizeSession(sessionId) { prompt ->
                        summarizeCall(usedProvider, usedModel.id, keyStore.getKeys(usedProvider.id), prompt)
                    }
                    if (db.chatSessionDao().get(sessionId) != null &&
                        (db.memoryStateDao().get(sessionId)?.summarizedCount ?: 0) > before) {
                        memory.refreshGlobalSummary { prompt ->
                            summarizeCall(usedProvider, usedModel.id, keyStore.getKeys(usedProvider.id), prompt)
                        }
                    }
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) { /* Keep the full archive for a later attempt. */ }
            }
        }

        return displayReply
    }

    private suspend fun streamWithKeyRotation(
        provider: Provider,
        modelId: String,
        keys: List<String>,
        messages: List<ChatMessageDto>,
        temperature: Double,
        onToken: (String) -> Unit
    ): String {
        val attempts: List<String> = if (keys.isEmpty()) listOf("") else keys
        var lastError: ProviderException? = null

        for (key in attempts) {
            val received = StringBuilder()
            try {
                langChainStream(client, provider, modelId, key, messages, temperature)
                    .collect { chunk ->
                        received.append(chunk)
                        onToken(chunk)
                    }
                if (received.isEmpty()) {
                    // Some compatible endpoints do not support SSE. Try a normal
                    // completion once only if nothing was displayed.
                    val plain = try { client.chat(provider, modelId, key, messages, temperature) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: ProviderException) { throw e }
                    catch (_: Exception) { throw ProviderException("Connection failed. Check your internet and try again.") }
                    if (plain.isBlank()) throw ProviderException("The provider returned an empty response. Check the model selection.")
                    onToken(plain)
                    return plain
                }
                return received.toString()
            } catch (e: ProviderException) {
                if (received.isNotEmpty()) throw ProviderException(
                    "${e.message} No automatic retry was made after text appeared.",
                    e.statusCode, partialResponse = true, retryable = false)
                if (!e.retryable) throw e
                if (e.statusCode in listOf(400, 405, 501)) {
                    try {
                        val plain = client.chat(provider, modelId, key, messages, temperature)
                        if (plain.isNotBlank()) { onToken(plain); return plain }
                    } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                    catch (_: Exception) { /* report the original streaming error */ }
                }
                lastError = e
                // Only rotate keys on auth failures before any token arrived.
                if ((e.statusCode == 401 || e.statusCode == 403) && received.isEmpty()) {
                    continue
                }
                throw e
            }
        }
        throw lastError ?: ProviderException("All API keys were rejected for ${provider.name}.")
    }

    private suspend fun summarizeCall(
        provider: Provider,
        modelId: String,
        keys: List<String>,
        prompt: String
    ): String {
        val attempts: List<String> = if (keys.isEmpty()) listOf("") else keys
        var lastError: ProviderException? = null
        for (key in attempts) {
            try {
                return client.chat(
                    provider, modelId, key,
                    listOf(
                        ChatMessageDto("system", "You are a summarizer."),
                        ChatMessageDto("user", prompt)
                    ),
                    0.3
                )
            } catch (e: ProviderException) {
                lastError = e
                if (e.statusCode != 401 && e.statusCode != 403) throw e
            }
        }
        throw lastError ?: ProviderException("Summarization failed.")
    }

    suspend fun clearChat(sessionId: Long) {
        chatStore.clearChat(sessionId)
    }
}
