package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.api.ChatRepository
import com.personalassistant.data.api.ProviderException
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.ui.voice.Speaker
import com.personalassistant.ui.voice.VoiceHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

enum class LiveState { Idle, Listening, Thinking, Speaking }

data class LiveVoiceUiState(
    val liveState: LiveState = LiveState.Idle,
    /** Live mic level 0..1 for the sound bars. */
    val micLevel: Float = 0f,
    /** Subtitle: what the user just said. */
    val userSubtitle: String = "",
    /** Subtitle: what the AI is saying. */
    val aiSubtitle: String = "",
    val error: String? = null,
    val agentName: String = "Nova",
    val searchEnabled: Boolean = false
)

/**
 * Voice-to-voice loop for the live mode:
 *   listen (STT) -> send to AI (streaming) -> speak reply (TTS) -> listen again.
 * The mic level drives the sound-bar animation; subtitles show both sides.
 */
class LiveVoiceViewModel(
    private val repository: ChatRepository,
    private val prefs: AppPreferences,
    private val voice: VoiceHelper,
    private val speaker: Speaker
) : ViewModel() {

    private val _state = MutableStateFlow(LiveVoiceUiState())
    val state: StateFlow<LiveVoiceUiState> = _state

    private var loopJob: Job? = null
    private var running = false

    init {
        viewModelScope.launch {
            prefs.agentName.collect { name ->
                _state.value = _state.value.copy(agentName = name)
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        // Mark ownership before the loop starts so chat dictation/wake recognition
        // cannot take over the shared recognizer during a minimize transition.
        _state.value = _state.value.copy(liveState = LiveState.Listening, error = null)
        loopJob = viewModelScope.launch { loop() }
    }

    /** Manual interruption; this is not full-duplex voice activity detection. */
    fun interruptAndListen() {
        stop()
        start()
    }

    fun setSearchEnabled(enabled: Boolean) { _state.value = _state.value.copy(searchEnabled = enabled) }

    fun stop() {
        running = false
        loopJob?.cancel()
        loopJob = null
        voice.stop()
        speaker.stop()
        _state.value = _state.value.copy(liveState = LiveState.Idle, micLevel = 0f)
    }

    private suspend fun loop() {
        while (running) {
            // 1) Listen.
            _state.value = _state.value.copy(liveState = LiveState.Listening, micLevel = 0f)
            val heard = listenOnce()
            if (!running) break
            if (heard.isNullOrBlank()) {
                delay(300)
                continue
            }
            _state.value = _state.value.copy(userSubtitle = heard)

            // 2) Think (streaming AI reply).
            _state.value = _state.value.copy(liveState = LiveState.Thinking, aiSubtitle = "")
            val sessionId = prefs.activeSessionId.first()
            if (sessionId == 0L) {
                _state.value = _state.value.copy(
                    liveState = LiveState.Idle,
                    error = "No active chat. Open the chat first."
                )
                break
            }
            val reply = try {
                repository.sendUserMessage(sessionId, heard, search = _state.value.searchEnabled) { chunk ->
                    _state.value = _state.value.copy(
                        aiSubtitle = _state.value.aiSubtitle + chunk
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ProviderException) {
                _state.value = _state.value.copy(error = e.message)
                delay(800)
                continue
            } catch (_: Exception) {
                _state.value = _state.value.copy(error = "Something went wrong.")
                delay(800)
                continue
            }

            // 3) Speak and show the final translated reply, if any.
            _state.value = _state.value.copy(liveState = LiveState.Speaking, aiSubtitle = reply)
            if (!speakAndWait(reply)) {
                _state.value = _state.value.copy(error = "Text-to-speech failed or timed out. Check your device's speech settings.")
                break
            }
            if (!running) break
        }
        running = false
        _state.value = _state.value.copy(liveState = LiveState.Idle, micLevel = 0f)
    }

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
                    if (!message.startsWith("Didn't catch")) {
                        running = false
                        _state.value = _state.value.copy(error = message)
                    }
                    if (!cont.isCompleted) cont.resume(null) {}
                },
                onPartial = { partial -> _state.value = _state.value.copy(userSubtitle = partial) },
                onLevel = { level ->
                    _state.value = _state.value.copy(micLevel = level)
                }
            )
            cont.invokeOnCancellation { voice.stop() }
        }
    }

    private suspend fun speakAndWait(text: String): Boolean {
        val chatLang = prefs.chatLanguage.first()
        val voiceName = prefs.voiceName.first()
        val voiceStyle = prefs.voiceStyle.first()
        if (!speaker.awaitReady()) return false
        val completed = kotlinx.coroutines.withTimeoutOrNull((text.length * 110L).coerceIn(60000L, 300000L)) {
            kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
                speaker.setLanguage(
                    if (chatLang == "bn" || text.any { it in '\u0980'..'\u09FF' }) Locale("bn", "IN") else Locale.getDefault()
                )
                speaker.selectVoice(voiceName)
                speaker.setStyle(voiceStyle)
                speaker.speak(
                    text,
                    onStart = { if (cont.isActive) _state.value = _state.value.copy(micLevel = 0.7f) },
                    onDone = {
                        _state.value = _state.value.copy(micLevel = 0f)
                        if (cont.isActive) cont.resume(true) {}
                    },
                    onError = { if (cont.isActive) cont.resume(false) {} }
                )
                cont.invokeOnCancellation { speaker.stop() }
            }
        }
        return completed == true
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    override fun onCleared() {
        super.onCleared()
        stop()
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
                return LiveVoiceViewModel(repository, prefs, voice, speaker) as T
            }
        }
    }
}
