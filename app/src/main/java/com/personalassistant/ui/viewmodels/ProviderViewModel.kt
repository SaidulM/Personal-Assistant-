package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.api.Provider
import com.personalassistant.data.api.ProviderCatalog
import com.personalassistant.data.api.ProviderClient
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.data.prefs.SecureKeyStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class CheckState { Idle, Checking, Valid, Invalid }

data class ProviderUiState(
    val provider: Provider,
    val savedKeys: List<String> = emptyList(),
    val keyInput: String = "",
    val checkState: CheckState = CheckState.Idle,
    val selectedModelId: String = AppPreferences.AUTO,
    val isActive: Boolean = false
)

class ProviderViewModel(
    private val client: ProviderClient,
    private val keyStore: SecureKeyStore,
    private val prefs: AppPreferences
) : ViewModel() {

    private val _states = MutableStateFlow<List<ProviderUiState>>(emptyList())
    val states: StateFlow<List<ProviderUiState>> = _states

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val activeId = prefs.activeProviderId.firstOrNull() ?: "groq"
            _states.value = ProviderCatalog.providers.map { provider ->
                val existing = _states.value.firstOrNull { it.provider.id == provider.id }
                ProviderUiState(
                    provider = provider,
                    savedKeys = keyStore.getKeys(provider.id),
                    keyInput = existing?.keyInput ?: "",
                    checkState = existing?.checkState ?: CheckState.Idle,
                    selectedModelId = prefs.selectedModel(provider.id),
                    isActive = provider.id == activeId
                )
            }
        }
    }

    fun onKeyInput(providerId: String, value: String) {
        update(providerId) { it.copy(keyInput = value, checkState = CheckState.Idle) }
    }

    /** Step 1 of the flow: verify the typed key against the provider. */
    fun checkKey(providerId: String) {
        val current = _states.value.firstOrNull { it.provider.id == providerId } ?: return
        val key = current.keyInput.trim()
        if (key.isEmpty()) return
        update(providerId) { it.copy(checkState = CheckState.Checking) }
        viewModelScope.launch {
            val ok = if (current.provider.requiresKey) {
                client.validateKey(current.provider, key)
            } else {
                client.validateKey(current.provider, "")
            }
            update(providerId) {
                it.copy(checkState = if (ok) CheckState.Valid else CheckState.Invalid)
            }
        }
    }

    /** Step 2: only enabled after a successful check. Saves the key securely. */
    fun saveKey(providerId: String) {
        val current = _states.value.firstOrNull { it.provider.id == providerId } ?: return
        if (current.checkState != CheckState.Valid) return
        keyStore.addKey(providerId, current.keyInput.trim())
        update(providerId) { it.copy(keyInput = "", checkState = CheckState.Idle) }
        refresh()
    }

    /** Local providers (Ollama) need no key — one tap enables them. */
    fun enableLocalProvider(providerId: String) {
        val current = _states.value.firstOrNull { it.provider.id == providerId } ?: return
        if (current.provider.requiresKey) return
        viewModelScope.launch {
            val ok = client.validateKey(current.provider, "")
            if (ok) {
                keyStore.addKey(providerId, "local")
                refresh()
            } else {
                update(providerId) { it.copy(checkState = CheckState.Invalid) }
            }
        }
    }

    fun removeKey(providerId: String, key: String) {
        keyStore.removeKey(providerId, key)
        refresh()
    }

    fun selectModel(providerId: String, modelId: String) {
        viewModelScope.launch {
            prefs.setSelectedModel(providerId, modelId)
            update(providerId) { it.copy(selectedModelId = modelId) }
        }
    }

    fun setActive(providerId: String) {
        viewModelScope.launch {
            prefs.setActiveProvider(providerId)
            refresh()
        }
    }

    private fun update(providerId: String, transform: (ProviderUiState) -> ProviderUiState) {
        _states.value = _states.value.map {
            if (it.provider.id == providerId) transform(it) else it
        }
    }

    companion object {
        fun factory(
            client: ProviderClient,
            keyStore: SecureKeyStore,
            prefs: AppPreferences
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ProviderViewModel(client, keyStore, prefs) as T
            }
        }
    }
}

private suspend fun kotlinx.coroutines.flow.Flow<String>.firstOrNull(): String? =
    try {
        first()
    } catch (_: Exception) {
        null
    }
