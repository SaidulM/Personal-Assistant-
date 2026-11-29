package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.api.ChatRepository
import com.personalassistant.data.api.ProviderException
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.ui.voice.Speaker
import com.personalassistant.ui.voice.VoiceHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatUiState(
    val messages: List<MessageEntity> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val hasProvider: Boolean = false,
    val providerName: String = "",
    val modelName: String = "",
    val isModelFree: Boolean = false,
    val isListening: Boolean = false,
    val isWakeListening: Boolean = false,
    val wakeWordActive: Boolean = false,
    val agentName: String = "Nova"
)

class ChatViewModel(
    private val repository: ChatRepository,
    private val prefs: AppPreferences,
    private val voice: VoiceHelper,
    private val speaker: Speaker
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state

    private var sendJob: Job? = null
    private var wakeJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                repository.messages,
                prefs.agentName,
                prefs.wakeWordEnabled
            ) { messages, agentName, wakeEnabled ->
                Triple(messages, agentName, wakeEnabled)
            }.collect { (messages, agentName, wakeEnabled) ->
                _state.value = _state.value.copy(
                    messages = messages,
                    agentName = agentName,
                    isWakeListening = wakeEnabled
                )
                refreshProviderInfo()
                if (wakeEnabled) startWakeWordLoop() else stopWakeWordLoop()
            }
        }
    }

    private suspend fun refreshProviderInfo() {
        val has = repository.hasAnyProvider()
        val provider = if (has) repository.activeProvider() else null
        val model = provider?.let { repository.activeModel(it) }
        _state.value = _state.value.copy(
            hasProvider = has,
            providerName = provider?.name ?: "",
            modelName = model?.displayName ?: "",
            isModelFree = model?.isFree ?: false
        )
    }

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _state.value.isLoading) return
        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, error = null)
            try {
                val reply = repository.sendUserMessage(trimmed)
                if (prefs.ttsEnabled.firstOrNull() == true) speaker.speak(reply)
            } catch (e: ProviderException) {
                _state.value = _state.value.copy(error = e.message)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    error = "Something went wrong. Check your connection and try again."
                )
            } finally {
                _state.value = _state.value.copy(isLoading = false)
            }
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun newChat() {
        viewModelScope.launch {
            repository.clearChat()
            speaker.stop()
        }
    }

    /** Switches the active provider + model from the chat screen. */
    fun switchProviderModel(providerId: String, modelId: String) {
        viewModelScope.launch {
            prefs.setActiveProvider(providerId)
            prefs.setSelectedModel(providerId, modelId)
            refreshProviderInfo()
        }
    }

    // -----------------------------------------------------------------------
    // Voice transcription (mic button): voice -> text in the input field.
    // -----------------------------------------------------------------------

    fun transcribe(
        onText: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        _state.value = _state.value.copy(isListening = true)
        voice.startListening(
            onResult = { text ->
                _state.value = _state.value.copy(isListening = false)
                onText(text)
            },
            onError = { message ->
                _state.value = _state.value.copy(isListening = false)
                onError(message)
            }
        )
    }

    fun stopTranscribing() {
        voice.stop()
        _state.value = _state.value.copy(isListening = false)
    }

    // -----------------------------------------------------------------------
    // Wake word: keep listening until the agent's name is heard, then capture
    // the next utterance and send it as a message.
    // -----------------------------------------------------------------------

    private fun startWakeWordLoop() {
        if (wakeJob?.isActive == true) return
        wakeJob = viewModelScope.launch {
            while (true) {
                val heard = listenOnce()
                if (heard != null && heard.contains(_state.value.agentName, ignoreCase = true)) {
                    _state.value = _state.value.copy(wakeWordActive = true)
                    val query = listenOnce()
                    _state.value = _state.value.copy(wakeWordActive = false)
                    if (!query.isNullOrBlank()) {
                        // Strip the wake word itself if repeated.
                        val clean = query.replace(
                            Regex("(?i)\\b${Regex.escape(_state.value.agentName)}\\b"),
                            ""
                        ).trim().trim(',', '.', '!')
                        if (clean.isNotBlank()) send(clean)
                    }
                }
                delay(300)
            }
        }
    }

    private fun stopWakeWordLoop() {
        wakeJob?.cancel()
        wakeJob = null
        _state.value = _state.value.copy(wakeWordActive = false)
    }

    /** One recognition pass; returns the transcript or null on error/silence. */
    private suspend fun listenOnce(): String? {
        return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            voice.startListening(
                onResult = { text -> if (!cont.isCompleted) cont.resume(text) {} },
                onError = { if (!cont.isCompleted) cont.resume(null) {} }
            )
            cont.invokeOnCancellation { voice.stop() }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voice.stop()
        speaker.shutdown()
    }

    companion object {
        fun factory(
            repository: ChatRepository,
            prefs: AppPreferences,
            voice: VoiceHelper,
            speaker: Speaker
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(repository, prefs, voice, speaker) as T
            }
        }
    }
}

private suspend fun kotlinx.coroutines.flow.Flow<Boolean>.firstOrNull(): Boolean? =
    try {
        kotlinx.coroutines.flow.first(this)
    } catch (_: Exception) {
        null
    }
