package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.data.prefs.SecureKeyStore
import com.personalassistant.data.search.BraveSearch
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
    val uiLanguage: String = "en",
    val chatLanguage: String = "auto",
    val sttLanguage: String = "bn-IN",
    val translationEnabled: Boolean = false,
    val autoUpdateEnabled: Boolean = true,
    val configuredKeyCount: Int = 0,
    val searchKeyInput: String = "",
    val searchKeyStatus: String = "",
    val searchKeyValid: Boolean = false,
    val searchKeySaved: Boolean = false
)

private data class LanguageSettings(val ui: String, val chat: String, val stt: String, val translate: Boolean, val update: Boolean)

class SettingsViewModel(
    private val prefs: AppPreferences,
    private val keyStore: SecureKeyStore,
    private val search: BraveSearch
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state

    init {
        viewModelScope.launch {
            combine(
                combine(prefs.agentName, prefs.wakeWordEnabled, prefs.ttsEnabled,
                    prefs.temperature, prefs.systemPrompt) { name, wake, tts, temp, prompt ->
                    SettingsUiState(agentName = name, wakeWordEnabled = wake, ttsEnabled = tts,
                        temperature = temp, systemPrompt = prompt)
                },
                combine(prefs.uiLanguage, prefs.chatLanguage, prefs.sttLanguage,
                    prefs.translationEnabled, prefs.autoUpdateEnabled) { ui, chat, stt, translate, update ->
                    LanguageSettings(ui, chat, stt, translate, update)
                }
            ) { base, language ->
                base.copy(uiLanguage = language.ui, chatLanguage = language.chat,
                    sttLanguage = language.stt, translationEnabled = language.translate,
                    autoUpdateEnabled = language.update,
                    configuredKeyCount = keyStore.configuredProviderIds().sumOf { keyStore.getKeys(it).size },
                    searchKeyInput = _state.value.searchKeyInput,
                    searchKeyStatus = _state.value.searchKeyStatus,
                    searchKeyValid = _state.value.searchKeyValid,
                    searchKeySaved = keyStore.getBraveSearchKey().isNotBlank())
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

    fun setUiLanguage(lang: String) {
        viewModelScope.launch { prefs.setUiLanguage(lang) }
    }

    fun setChatLanguage(lang: String) {
        viewModelScope.launch { prefs.setChatLanguage(lang) }
    }

    fun setSttLanguage(tag: String) {
        viewModelScope.launch { prefs.setSttLanguage(tag) }
    }

    fun setTranslationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setTranslationEnabled(enabled) }
    }

    fun setAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoUpdateEnabled(enabled) }
    }

    fun setSearchEngine(id: String) { viewModelScope.launch { prefs.setSearchEngine(id) } }
    fun setAutoSearch(enabled: Boolean) { viewModelScope.launch { prefs.setAutoSearch(enabled) } }
    fun setVoiceStyle(id: String) { viewModelScope.launch { prefs.setVoiceStyle(id) } }
    fun setVoiceName(name: String) { viewModelScope.launch { prefs.setVoiceName(name) } }

    fun setSearchKeyInput(value: String) {
        _state.value = _state.value.copy(searchKeyInput = value, searchKeyValid = false, searchKeyStatus = "")
    }

    fun checkSearchKey() {
        val key = _state.value.searchKeyInput.trim()
        if (key.isBlank()) return
        _state.value = _state.value.copy(searchKeyStatus = "Checking…", searchKeyValid = false)
        viewModelScope.launch {
            val status = try { search.search("weather", key); "Key checked. Save to use it." }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { e.message ?: "Search key check failed." }
            if (_state.value.searchKeyInput.trim() == key) {
                _state.value = _state.value.copy(searchKeyStatus = status, searchKeyValid = status == "Key checked. Save to use it.")
            }
        }
    }

    fun saveSearchKey() {
        if (!_state.value.searchKeyValid) return
        keyStore.setBraveSearchKey(_state.value.searchKeyInput)
        _state.value = _state.value.copy(searchKeySaved = true, searchKeyInput = "", searchKeyValid = false, searchKeyStatus = "Saved securely.")
    }

    fun removeSearchKey() {
        keyStore.removeBraveSearchKey()
        _state.value = _state.value.copy(searchKeySaved = false, searchKeyStatus = "Search key removed.")
    }

    /** Removes every saved API key from encrypted storage. */
    fun removeAllKeys() {
        keyStore.clearAll()
        _state.value = _state.value.copy(configuredKeyCount = 0, searchKeySaved = false)
    }

    companion object {
        fun factory(
            prefs: AppPreferences,
            keyStore: SecureKeyStore,
            search: BraveSearch
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(prefs, keyStore, search) as T
            }
        }
    }
}
