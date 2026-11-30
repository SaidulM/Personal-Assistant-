package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.api.ChatRepository
import com.personalassistant.data.api.ProviderException
import com.personalassistant.data.db.ChatSessionEntity
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.ui.voice.Speaker
import com.personalassistant.ui.voice.VoiceHelper
import com.personalassistant.ui.voice.WakePhrase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class ChatUiState(
    val messages: List<MessageEntity> = emptyList(),
    val sessions: List<ChatSessionEntity> = emptyList(),
    val activeSessionId: Long = 0L,
    val isLoading: Boolean = false,
    val streamingText: String = "",
    val error: String? = null,
    val hasProvider: Boolean = false,
    val providerName: String = "",
    val modelName: String = "",
    val isModelFree: Boolean = false,
    val isListening: Boolean = false,
    val partialTranscript: String = "",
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
    private var sendGeneration = 0L
    private var wakeJob: Job? = null
    private var chatVisible = false
    private var wakeEnabled = false
    private var voiceUnavailableReported = false

    init {
        viewModelScope.launch {
            combine(
                repository.sessions,
                prefs.activeSessionId,
                prefs.agentName,
                prefs.wakeWordEnabled
            ) { sessions, activeId, agentName, wakeEnabled ->
                Quad(sessions, activeId, agentName, wakeEnabled)
            }.collect { (sessions, activeId, agentName, wakeEnabled) ->
                // Ensure there is always an active session.
                val resolvedId = when {
                    activeId != 0L && sessions.any { it.id == activeId } -> activeId
                    sessions.isNotEmpty() -> sessions.first().id
                    else -> {
                        val id = repository.createSession()
                        prefs.setActiveSession(id)
                        id
                    }
                }
                if (resolvedId != activeId) prefs.setActiveSession(resolvedId)

                _state.value = _state.value.copy(
                    sessions = sessions,
                    activeSessionId = resolvedId,
                    agentName = agentName,
                    isWakeListening = wakeEnabled
                )
                refreshProviderInfo()
                this@ChatViewModel.wakeEnabled = wakeEnabled
                updateWakeListening()
            }
        }

        viewModelScope.launch {
            prefs.activeProviderId.collect { refreshProviderInfo() }
        }

        // Messages for the active session.
        viewModelScope.launch {
            prefs.activeSessionId.collectLatest { sessionId ->
                if (sessionId != 0L) {
                    repository.messagesFor(sessionId).collect { messages ->
                        _state.value = _state.value.copy(messages = messages)
                    }
                }
            }
        }
    }

    private data class Quad(
        val sessions: List<ChatSessionEntity>,
        val activeId: Long,
        val agentName: String,
        val wakeEnabled: Boolean
    )

    private suspend fun refreshProviderInfo() {
        val has = repository.hasAnyProvider()
        val provider = if (has) repository.activeProvider() else null
        val model = provider?.let { repository.activeModel(it) }
        val noAuto = if (provider == null || prefs.selectedModel(provider.id) != AppPreferences.AUTO) false else {
            val resolved = prefs.discoveredAutoModel(provider.id)
            resolved == com.personalassistant.data.api.AutoModelResolver.NO_KNOWN_MODEL ||
                (!prefs.paidAutoEnabled(provider.id) && resolved != null && !com.personalassistant.data.api.AutoModelResolver.isKnownFree(provider, resolved)) ||
                (resolved == null && !prefs.paidAutoEnabled(provider.id) && provider.bestFreeModel() == null)
        }
        _state.value = _state.value.copy(
            hasProvider = has,
            providerName = provider?.name ?: "",
            modelName = if (noAuto) "Auto · choose a model" else model?.displayName ?: "",
            isModelFree = model?.isFree ?: false
        )
    }

    fun setChatVisible(visible: Boolean, microphoneGranted: Boolean = false) {
        chatVisible = visible && microphoneGranted
        if (visible) viewModelScope.launch { refreshProviderInfo() }
        if (!visible) stopTranscribing()
        updateWakeListening()
    }

    private fun updateWakeListening() {
        val shouldListen = wakeEnabled && chatVisible && !_state.value.isListening && !_state.value.isLoading
        val available = !shouldListen || voice.isAvailable()
        if (shouldListen && available) {
            voiceUnavailableReported = false
            startWakeWordLoop()
        } else {
            stopWakeWordLoop()
            if (shouldListen && !available && !voiceUnavailableReported) {
                voiceUnavailableReported = true
                _state.value = _state.value.copy(error = "Speech recognition is unavailable. Install or enable a speech recognition service.")
            }
        }
        _state.value = _state.value.copy(isWakeListening = shouldListen && available)
    }

    // -----------------------------------------------------------------------
    // Sessions
    // -----------------------------------------------------------------------

    fun newChat() {
        cancelReplyForSessionChange()
        viewModelScope.launch {
            val id = repository.createSession()
            prefs.setActiveSession(id)
            speaker.stop()
        }
    }

    fun openSession(id: Long) {
        if (id != _state.value.activeSessionId) cancelReplyForSessionChange()
        viewModelScope.launch {
            prefs.setActiveSession(id)
        }
    }

    fun deleteSession(id: Long) {
        if (id == _state.value.activeSessionId) cancelReplyForSessionChange()
        viewModelScope.launch {
            repository.deleteSession(id)
            if (_state.value.activeSessionId == id) {
                val remaining = repository.sessions.first()
                val next = remaining.firstOrNull()?.id ?: repository.createSession()
                prefs.setActiveSession(next)
            }
        }
    }

    private fun cancelReplyForSessionChange() {
        sendGeneration++
        sendJob?.cancel()
        sendJob = null
        speaker.stop()
        _state.value = _state.value.copy(streamingText = "", isLoading = false, error = null)
        updateWakeListening()
    }

    /** Stop the current response or speech before sending the next message. */
    fun interruptReply() { cancelReplyForSessionChange() }

    fun renameSession(id: Long, title: String) {
        viewModelScope.launch { repository.renameSession(id, title) }
    }

    // -----------------------------------------------------------------------
    // Sending (streaming)
    // -----------------------------------------------------------------------

    fun send(text: String, thinking: Boolean = false, search: Boolean = false) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _state.value.isLoading) return
        val sessionId = _state.value.activeSessionId
        if (sessionId == 0L) return

        sendJob?.cancel()
        val generation = ++sendGeneration
        sendJob = viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, error = null, streamingText = "")
            updateWakeListening()
            try {
                val reply = repository.sendUserMessage(sessionId, trimmed, thinking, search) { chunk ->
                    if (generation == sendGeneration) _state.value = _state.value.copy(
                        streamingText = _state.value.streamingText + chunk
                    )
                }
                if (generation != sendGeneration) return@launch
                _state.value = _state.value.copy(streamingText = "")
                if (prefs.ttsEnabled.first()) {
                    val voiceName = prefs.voiceName.first()
                    val voiceStyle = prefs.voiceStyle.first()
                    if (!speaker.awaitReady()) {
                        _state.value = _state.value.copy(error = "Text-to-speech is not ready. Check your device speech settings.")
                        return@launch
                    }
                    speaker.setLanguage(if (reply.any { it in '\u0980'..'\u09FF' }) java.util.Locale("bn", "IN") else java.util.Locale.getDefault())
                    speaker.selectVoice(voiceName)
                    speaker.setStyle(voiceStyle)
                    kotlinx.coroutines.withTimeoutOrNull(60000) {
                        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                            speaker.speak(reply, onDone = { if (cont.isActive) cont.resume(Unit) {} })
                            cont.invokeOnCancellation { speaker.stop() }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ProviderException) {
                if (generation == sendGeneration) _state.value = _state.value.copy(error = e.message, streamingText = "")
            } catch (e: Exception) {
                if (generation == sendGeneration) _state.value = _state.value.copy(
                    error = "Something went wrong. Check your connection and try again.",
                    streamingText = ""
                )
            } finally {
                if (generation == sendGeneration) {
                    _state.value = _state.value.copy(isLoading = false)
                    updateWakeListening()
                }
            }
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun clearCurrentChat() {
        val id = _state.value.activeSessionId
        cancelReplyForSessionChange()
        viewModelScope.launch {
            if (id != 0L) repository.clearChat(id)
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
        viewModelScope.launch {
            stopWakeWordLoop()
            val lang = prefs.sttLanguage.first()
            _state.value = _state.value.copy(isListening = true, partialTranscript = "")
            voice.startListening(
                languageTag = lang,
                onResult = { text ->
                    _state.value = _state.value.copy(isListening = false, partialTranscript = "")
                    onText(text)
                    updateWakeListening()
                },
                onError = { message ->
                    _state.value = _state.value.copy(isListening = false, partialTranscript = "")
                    onError(message)
                    updateWakeListening()
                },
                onPartial = { partial ->
                    _state.value = _state.value.copy(partialTranscript = partial)
                }
            )
        }
    }

    fun stopTranscribing() {
        if (_state.value.isListening) voice.stop()
        _state.value = _state.value.copy(isListening = false, partialTranscript = "")
        updateWakeListening()
    }

    // -----------------------------------------------------------------------
    // Wake word: keep listening until the agent's name is heard, then capture
    // the next utterance and send it as a message.
    // -----------------------------------------------------------------------

    private fun startWakeWordLoop() {
        if (wakeJob?.isActive == true) return
        wakeJob = viewModelScope.launch {
            while (true) {
                try {
                    val heard = listenOnce()
                    val suffix = heard?.let { WakePhrase.extract(it, _state.value.agentName) }
                    if (suffix != null) {
                        _state.value = _state.value.copy(wakeWordActive = true)
                        val query = suffix.ifBlank { listenOnce().orEmpty() }
                        _state.value = _state.value.copy(wakeWordActive = false)
                        if (query.isNotBlank()) send(query)
                    }
                    delay(400)
                } catch (e: WakeRecognitionException) {
                    _state.value = _state.value.copy(wakeWordActive = false, isWakeListening = false, error = e.message)
                    break
                }
            }
        }
    }

    private fun stopWakeWordLoop() {
        wakeJob?.cancel()
        wakeJob = null
        _state.value = _state.value.copy(wakeWordActive = false)
    }

    private class WakeRecognitionException(message: String) : Exception(message)

    /** One recognition pass; silence retries, service failures stop the loop. */
    private suspend fun listenOnce(): String? {
        val lang = try {
            prefs.sttLanguage.first()
        } catch (_: Exception) {
            "bn-IN"
        }
        return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            voice.startListening(
                languageTag = lang,
                onResult = { text -> if (!cont.isCompleted) cont.resume(text) {} },
                onError = { message ->
                    if (cont.isActive) {
                        if (message.startsWith("Didn't catch")) cont.resume(null) {}
                        else cont.resumeWith(Result.failure(WakeRecognitionException(message)))
                    }
                }
            )
            cont.invokeOnCancellation { voice.stop() }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voice.stop()
        speaker.stop()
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
