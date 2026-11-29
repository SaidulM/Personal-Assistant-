package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.data.prefs.SecureKeyStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class SettingsUiState(
    val agentName: String = "Nova",
    val wakeWordEnabled: Boolean = false,
    val ttsEnabled: Boolean = false,
    val temperature: Float = 0.7f,
    val systemPrompt: String = AppPreferences.DEFAULT_SYSTEM_PROMPT,
    val configuredKeyCount: Int = 0
)

class SettingsViewModel(
    private val prefs: AppPreferences,
    private val keyStore: SecureKeyStore
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state

    init {
        viewModelScope.launch {
            combine(
                prefs.agentName,
                prefs.wakeWordEnabled,
                prefs.ttsEnabled,
                prefs.temperature,
                prefs.systemPrompt
            ) { agentName, wake, tts, temp, prompt ->
                SettingsUiState(
                    agentName = agentName,
                    wakeWordEnabled = wake,
                    ttsEnabled = tts,
                    temperature = temp,
                    systemPrompt = prompt,
                    configuredKeyCount = keyStore.configuredProviderIds()
                        .sumOf { keyStore.getKeys(it).size }
                )
            }.collect { _state.value = it }
        }
    }

    fun setAgentName(name: String) {
        viewModelScope.launch { prefs.setAgentName(name) }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setWakeWordEnabled(enabled) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setTtsEnabled(enabled) }
    }

    fun setTemperature(value: Float) {
        viewModelScope.launch { prefs.setTemperature(value) }
    }

    fun setSystemPrompt(prompt: String) {
        viewModelScope.launch { prefs.setSystemPrompt(prompt) }
    }

    /** Removes every saved API key from encrypted storage. */
    fun removeAllKeys() {
        keyStore.clearAll()
        _state.value = _state.value.copy(configuredKeyCount = 0)
    }

    companion object {
        fun factory(
            prefs: AppPreferences,
            keyStore: SecureKeyStore
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(prefs, keyStore) as T
            }
        }
    }
}
