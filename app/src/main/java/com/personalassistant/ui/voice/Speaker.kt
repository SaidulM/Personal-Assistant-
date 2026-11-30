package com.personalassistant.ui.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SpeechVoice(val name: String, val locale: String, val networkRequired: Boolean)

/**
 * Text-to-speech for reading replies aloud (used by the live voice mode).
 * Reports utterance start/done so the UI can animate while speaking.
 */
class Speaker(context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false
    private val _voices = MutableStateFlow<List<SpeechVoice>>(emptyList())
    val voices: StateFlow<List<SpeechVoice>> = _voices

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.setSpeechRate(1.0f)
                ready = true
                _voices.value = tts?.voices.orEmpty().map { SpeechVoice(it.name, it.locale.toLanguageTag(), it.isNetworkConnectionRequired) }
                    .sortedWith(compareBy({ it.locale }, { it.name }))
            }
        }
    }

    fun setLanguage(locale: Locale) {
        tts?.language = locale
    }

    /** Set language first, then apply the selected engine voice (if still installed). */
    fun selectVoice(name: String) {
        if (name.isBlank()) return
        val selected = tts?.voices?.firstOrNull { it.name == name }
        if (selected != null) tts?.voice = selected
    }

    fun speak(
        text: String,
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null,
        onError: (() -> Unit)? = null
    ) {
        if (!ready) {
            if (onError != null) onError() else onDone?.invoke()
            return
        }
        // Strip markdown-ish characters so TTS sounds natural.
        val clean = text.replace(Regex("[#*_`>\\[\\](){}|]"), " ")
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { onStart?.invoke() }
            override fun onDone(id: String?) { onDone?.invoke() }
            override fun onError(id: String?) { if (onError != null) onError() else onDone?.invoke() }
        })
        if (tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "assistant") != TextToSpeech.SUCCESS) {
            if (onError != null) onError() else onDone?.invoke()
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
