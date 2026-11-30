package com.personalassistant.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Non-sensitive settings only (model choice, agent name, toggles, languages).
 * API keys NEVER go here — see [SecureKeyStore].
 */
class AppPreferences(private val context: Context) {

    val activeProviderId: Flow<String> = context.dataStore.data.map {
        it[ACTIVE_PROVIDER] ?: ""
    }

    val activeSessionId: Flow<Long> = context.dataStore.data.map {
        it[ACTIVE_SESSION] ?: 0L
    }

    val agentName: Flow<String> = context.dataStore.data.map {
        it[AGENT_NAME] ?: "Nova"
    }

    val wakeWordEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[WAKE_WORD] ?: false
    }

    val searchEngine: Flow<String> = context.dataStore.data.map { it[SEARCH_ENGINE] ?: "duckduckgo" }
    val autoSearch: Flow<Boolean> = context.dataStore.data.map { it[AUTO_SEARCH] ?: true }
    suspend fun setSearchEngine(id: String) { if (id in listOf("duckduckgo", "google", "brave")) context.dataStore.edit { it[SEARCH_ENGINE] = id } }
    suspend fun setAutoSearch(enabled: Boolean) { context.dataStore.edit { it[AUTO_SEARCH] = enabled } }

    val autoMemorySummary: Flow<Boolean> = context.dataStore.data.map { it[booleanPreferencesKey("auto_memory_summary")] ?: false }
    suspend fun setAutoMemorySummary(enabled: Boolean) { context.dataStore.edit { it[booleanPreferencesKey("auto_memory_summary")] = enabled } }

    // Groq uploads microphone audio; only enabled after explicit user selection.
    val liveTranscriber: Flow<String> = context.dataStore.data.map { it[stringPreferencesKey("live_transcriber")] ?: "android" }
    suspend fun setLiveTranscriber(id: String) { if (id in listOf("android", "groq", "offline_bn")) context.dataStore.edit { it[stringPreferencesKey("live_transcriber")] = id } }

    val voiceStyle: Flow<String> = context.dataStore.data.map { it[VOICE_STYLE] ?: "natural" }
    suspend fun setVoiceStyle(id: String) { context.dataStore.edit { it[VOICE_STYLE] = id } }

    val voiceName: Flow<String> = context.dataStore.data.map { it[VOICE_NAME] ?: "" }

    suspend fun setVoiceName(name: String) { context.dataStore.edit { it[VOICE_NAME] = name } }

    suspend fun paidAutoEnabled(providerId: String): Boolean =
        context.dataStore.data.first()[booleanPreferencesKey("paid_auto_$providerId")] ?: false

    suspend fun setPaidAutoEnabled(providerId: String, enabled: Boolean) {
        context.dataStore.edit {
            it[booleanPreferencesKey("paid_auto_$providerId")] = enabled
            it.remove(stringPreferencesKey("auto_model_$providerId"))
        }
    }

    val ttsEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[TTS] ?: false
    }

    val temperature: Flow<Float> = context.dataStore.data.map {
        it[TEMPERATURE] ?: 0.7f
    }

    val systemPrompt: Flow<String> = context.dataStore.data.map {
        it[SYSTEM_PROMPT] ?: DEFAULT_SYSTEM_PROMPT
    }

    val bufferSize: Flow<Int> = context.dataStore.data.map {
        it[BUFFER_SIZE] ?: 8
    }

    /** "en" or "bn" — language of the app UI. */
    val uiLanguage: Flow<String> = context.dataStore.data.map {
        it[UI_LANGUAGE] ?: "en"
    }

    /** "en", "bn" or "auto" — language the user chats in. */
    val chatLanguage: Flow<String> = context.dataStore.data.map {
        it[CHAT_LANGUAGE] ?: "auto"
    }

    /** BCP-47 tag for speech recognition, e.g. "bn-IN", "en-IN", "en-US". */
    val sttLanguage: Flow<String> = context.dataStore.data.map {
        it[STT_LANGUAGE] ?: "bn-IN"
    }

    /** Translate Bengali <-> English around the AI call for better reasoning. */
    val translationEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[TRANSLATION] ?: false
    }

    val autoUpdateEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[AUTO_UPDATE] ?: true
    }

    // Ordered provider IDs only; secrets remain in the encrypted key store.
    val fallbackOrder: Flow<List<String>> = context.dataStore.data.map { p ->
        p[FALLBACK_ORDER].orEmpty().split(',').filter { it.isNotBlank() }.distinct()
    }
    suspend fun fallbackKeyOffset(providerId: String): Int =
        context.dataStore.data.first()[intPreferencesKey("fallback_offset_$providerId")] ?: 0
    suspend fun setFallbackKeyOffset(providerId: String, offset: Int) {
        context.dataStore.edit { it[intPreferencesKey("fallback_offset_$providerId")] = offset }
    }
    suspend fun setFallbackOrder(ids: List<String>) {
        context.dataStore.edit { it[FALLBACK_ORDER] = ids.distinct().joinToString(",") }
    }

    val lastUpdateCheck: Flow<Long> = context.dataStore.data.map {
        it[LAST_UPDATE_CHECK] ?: 0L
    }

    /** Selected model per provider; "AUTO" means the provider's best free model. */
    suspend fun selectedModel(providerId: String): String =
        context.dataStore.data.first()[modelKey(providerId)] ?: AUTO

    suspend fun discoveredAutoModel(providerId: String): String? =
        context.dataStore.data.first()[stringPreferencesKey("auto_model_$providerId")]

    suspend fun setDiscoveredAutoModel(providerId: String, modelId: String?, expectedPaidAuto: Boolean? = null) {
        val key = stringPreferencesKey("auto_model_$providerId")
        context.dataStore.edit {
            val paid = it[booleanPreferencesKey("paid_auto_$providerId")] ?: false
            if (expectedPaidAuto == null || expectedPaidAuto == paid) {
                if (modelId == null) it.remove(key) else it[key] = modelId
            }
        }
    }

    suspend fun setActiveProvider(id: String) {
        context.dataStore.edit { it[ACTIVE_PROVIDER] = id }
    }

    suspend fun setActiveSession(id: Long) {
        context.dataStore.edit { it[ACTIVE_SESSION] = id }
    }

    suspend fun setSelectedModel(providerId: String, modelId: String) {
        context.dataStore.edit { it[modelKey(providerId)] = modelId }
    }

    suspend fun setAgentName(name: String) {
        context.dataStore.edit { it[AGENT_NAME] = name.trim().ifBlank { "Nova" } }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[WAKE_WORD] = enabled }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[TTS] = enabled }
    }

    suspend fun setTemperature(value: Float) {
        context.dataStore.edit { it[TEMPERATURE] = value }
    }

    suspend fun setSystemPrompt(prompt: String) {
        context.dataStore.edit { it[SYSTEM_PROMPT] = prompt }
    }

    suspend fun setBufferSize(size: Int) {
        context.dataStore.edit { it[BUFFER_SIZE] = size.coerceIn(2, 50) }
    }

    suspend fun setUiLanguage(lang: String) {
        context.dataStore.edit { it[UI_LANGUAGE] = lang }
    }

    suspend fun setChatLanguage(lang: String) {
        context.dataStore.edit { it[CHAT_LANGUAGE] = lang }
    }

    suspend fun setSttLanguage(tag: String) {
        context.dataStore.edit { it[STT_LANGUAGE] = tag }
    }

    suspend fun setTranslationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[TRANSLATION] = enabled }
    }

    suspend fun setAutoUpdateEnabled(enabled: Boolean) {
        context.dataStore.edit { it[AUTO_UPDATE] = enabled }
    }

    suspend fun setLastUpdateCheck(time: Long) {
        context.dataStore.edit { it[LAST_UPDATE_CHECK] = time }
    }

    private fun modelKey(providerId: String) = stringPreferencesKey("model_$providerId")

    companion object {
        const val AUTO = "AUTO"
        const val DEFAULT_SYSTEM_PROMPT =
            "You are a helpful personal assistant. Answer clearly and concisely. " +
                "Remember what the user tells you and use it in future replies."

        private val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        private val ACTIVE_SESSION = longPreferencesKey("active_session")
        private val AGENT_NAME = stringPreferencesKey("agent_name")
        private val WAKE_WORD = booleanPreferencesKey("wake_word")
        private val SEARCH_ENGINE = stringPreferencesKey("public_search_engine")
        private val AUTO_SEARCH = booleanPreferencesKey("automatic_search")
        private val VOICE_STYLE = stringPreferencesKey("voice_style")
        private val VOICE_NAME = stringPreferencesKey("voice_name")
        private val TTS = booleanPreferencesKey("tts")
        private val TEMPERATURE = floatPreferencesKey("temperature")
        private val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        private val BUFFER_SIZE = intPreferencesKey("buffer_size")
        private val UI_LANGUAGE = stringPreferencesKey("ui_language")
        private val CHAT_LANGUAGE = stringPreferencesKey("chat_language")
        private val STT_LANGUAGE = stringPreferencesKey("stt_language")
        private val TRANSLATION = booleanPreferencesKey("translation")
        private val AUTO_UPDATE = booleanPreferencesKey("auto_update")
        private val FALLBACK_ORDER = stringPreferencesKey("fallback_order")
        private val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
    }
}
