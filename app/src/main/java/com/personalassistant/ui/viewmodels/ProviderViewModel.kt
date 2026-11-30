package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.api.ModelInfo
import com.personalassistant.data.api.AutoModelResolver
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
    val isActive: Boolean = false,
    val paidAutoEnabled: Boolean = false,
    /** Live models fetched from the provider (empty = not fetched yet). */
    val liveModelIds: List<String> = emptyList(),
    val isFetchingModels: Boolean = false,
    val hasFetchedModels: Boolean = false,
    val modelError: String? = null
) {
    /**
     * Models to display: catalog models (with FREE/PAID badges) first, then any
     * live-only models the provider exposes that are not in the catalog.
     */
    fun displayModels(): List<ModelInfo> {
        val catalog = provider.models
        val extra = liveModelIds
            .filter { id -> catalog.none { it.id == id } }
            .map { ModelInfo(it, it, isFree = false) }
        return catalog + extra
    }
}

class ProviderViewModel(
    private val client: ProviderClient,
    private val keyStore: SecureKeyStore,
    private val prefs: AppPreferences
) : ViewModel() {

    private val _states = MutableStateFlow<List<ProviderUiState>>(emptyList())
    val states: StateFlow<List<ProviderUiState>> = _states

    init {
        viewModelScope.launch {
            refreshStates()
            _states.value.filter { it.savedKeys.isNotEmpty() }.forEach { fetchLiveModels(it.provider.id) }
        }
    }

    fun refresh() { viewModelScope.launch { refreshStates() } }

    private suspend fun refreshStates() {
            val activeId = prefs.activeProviderId.first()
            _states.value = ProviderCatalog.providers.map { provider ->
                val existing = _states.value.firstOrNull { it.provider.id == provider.id }
                ProviderUiState(
                    provider = provider,
                    savedKeys = keyStore.getKeys(provider.id),
                    keyInput = existing?.keyInput ?: "",
                    checkState = existing?.checkState ?: CheckState.Idle,
                    selectedModelId = prefs.selectedModel(provider.id),
                    isActive = provider.id == activeId,
                    paidAutoEnabled = prefs.paidAutoEnabled(provider.id),
                    liveModelIds = existing?.liveModelIds ?: emptyList(),
                    isFetchingModels = existing?.isFetchingModels ?: false,
                    hasFetchedModels = existing?.hasFetchedModels ?: false,
                    modelError = existing?.modelError
                )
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
            val ok = client.validateKey(current.provider, key)
            update(providerId) {
                if (it.keyInput.trim() != key || it.checkState != CheckState.Checking) it
                else it.copy(checkState = if (ok) CheckState.Valid else CheckState.Invalid)
            }
        }
    }

    /**
     * Step 2: only enabled after a successful check. Saves the key securely,
     * fetches the live model list, and auto-selects the best free model when
     * the user has not chosen one yet.
     */
    fun saveKey(providerId: String) {
        val current = _states.value.firstOrNull { it.provider.id == providerId } ?: return
        if (current.checkState != CheckState.Valid) return
        val key = current.keyInput.trim()
        keyStore.addKey(providerId, key)
        update(providerId) { it.copy(keyInput = "", checkState = CheckState.Idle) }
        viewModelScope.launch {
            // The user has explicitly added this provider: make it active, rather
            // than leaving the unrelated old/default provider active.
            prefs.setActiveProvider(providerId)
            prefs.setDiscoveredAutoModel(providerId, null)
            refresh()
            fetchLiveModels(providerId, key)
        }
    }

    /** Fetches the provider's live model list for the model picker. */
    fun fetchLiveModels(providerId: String, apiKey: String? = null) {
        val current = _states.value.firstOrNull { it.provider.id == providerId } ?: return
        val key = apiKey ?: keyStore.getKeys(providerId).firstOrNull() ?: ""
        update(providerId) { it.copy(isFetchingModels = true, modelError = null) }
        viewModelScope.launch {
            val result = client.discoverModelIds(current.provider, key)
            result.onSuccess { ids ->
                if (ids.isNotEmpty()) {
                    val paid = prefs.paidAutoEnabled(providerId)
                    prefs.setDiscoveredAutoModel(providerId, AutoModelResolver.resolve(current.provider, ids, paid), paid)
                }
                update(providerId) { it.copy(liveModelIds = ids, isFetchingModels = false, hasFetchedModels = true, modelError = null) }
            }.onFailure { error ->
                update(providerId) { it.copy(liveModelIds = emptyList(), isFetchingModels = false, hasFetchedModels = false, modelError = error.message ?: "Model discovery failed.") }
            }
        }
    }

    /** Local providers (Ollama) need no key — one tap enables them. */
    fun enableLocalProvider(providerId: String) {
        val current = _states.value.firstOrNull { it.provider.id == providerId } ?: return
        if (current.provider.requiresKey) return
        viewModelScope.launch {
            val ok = client.validateKey(current.provider, "")
            if (ok) {
                keyStore.addKey(providerId, "local")
                prefs.setActiveProvider(providerId)
                prefs.setDiscoveredAutoModel(providerId, null)
                refresh()
                fetchLiveModels(providerId, "")
            } else {
                update(providerId) { it.copy(checkState = CheckState.Invalid) }
            }
        }
    }

    fun moveKey(providerId: String, from: Int, to: Int) {
        keyStore.moveKey(providerId, from, to)
        viewModelScope.launch { prefs.setFallbackKeyOffset(providerId, 0) }
        refresh()
    }

    fun removeKey(providerId: String, key: String) {
        keyStore.removeKey(providerId, key)
        refresh()
    }

    fun setPaidAuto(providerId: String, enabled: Boolean) {
        viewModelScope.launch {
            prefs.setPaidAutoEnabled(providerId, enabled)
            val current = _states.value.firstOrNull { it.provider.id == providerId }
            if (current != null && current.liveModelIds.isNotEmpty()) {
                prefs.setDiscoveredAutoModel(providerId, AutoModelResolver.resolve(current.provider, current.liveModelIds, enabled), enabled)
            }
            refreshStates()
        }
    }

    fun selectModel(providerId: String, modelId: String) {
        viewModelScope.launch {
            prefs.setSelectedModel(providerId, modelId)
            prefs.setActiveProvider(providerId)
            refresh()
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
