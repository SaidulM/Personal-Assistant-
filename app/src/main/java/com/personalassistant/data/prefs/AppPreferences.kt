package com.personalassistant.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Non-sensitive settings only (model choice, agent name, toggles).
 * API keys NEVER go here — see [SecureKeyStore].
 */
class AppPreferences(private val context: Context) {

    val activeProviderId: Flow<String> = context.dataStore.data.map {
        it[ACTIVE_PROVIDER] ?: "groq"
    }

    val agentName: Flow<String> = context.dataStore.data.map {
        it[AGENT_NAME] ?: "Nova"
    }

    val wakeWordEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[WAKE_WORD] ?: false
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
        it[BUFFER_SIZE] ?: 10
    }

    /** Selected model per provider; "AUTO" means the provider's best model. */
    suspend fun selectedModel(providerId: String): String =
        context.dataStore.data.first()[modelKey(providerId)] ?: AUTO

    suspend fun setActiveProvider(id: String) {
        context.dataStore.edit { it[ACTIVE_PROVIDER] = id }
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

    private fun modelKey(providerId: String) = stringPreferencesKey("model_$providerId")

    companion object {
        const val AUTO = "AUTO"
        const val DEFAULT_SYSTEM_PROMPT =
            "You are a helpful personal assistant. Answer clearly and concisely. " +
                "Remember what the user tells you and use it in future replies."

        private val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        private val AGENT_NAME = stringPreferencesKey("agent_name")
        private val WAKE_WORD = booleanPreferencesKey("wake_word")
        private val TTS = booleanPreferencesKey("tts")
        private val TEMPERATURE = floatPreferencesKey("temperature")
        private val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        private val BUFFER_SIZE = intPreferencesKey("buffer_size")
    }
}
