package com.personalassistant.ui.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.os.Handler
import android.os.Looper
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

data class SpeechVoice(val name: String, val locale: String, val networkRequired: Boolean)

class Speaker(context: Context) {
    private var tts: TextToSpeech? = null
    private val readiness = MutableStateFlow(0) // 0 initializing, 1 ready, -1 failed
    private val generation = AtomicLong(0)
    private val _voices = MutableStateFlow<List<SpeechVoice>>(emptyList())
    val voices: StateFlow<List<SpeechVoice>> = _voices

    init {
        tts = TextToSpeech(context) { status ->
            // Post to the main queue so the constructor assignment completes first.
            Handler(Looper.getMainLooper()).post {
                if (status == TextToSpeech.SUCCESS && tts != null) {
                    tts?.language = Locale.getDefault()
                    tts?.setSpeechRate(1.0f)
                    _voices.value = tts?.voices.orEmpty().map { SpeechVoice(it.name, it.locale.toLanguageTag(), it.isNetworkConnectionRequired) }
                        .sortedWith(compareBy({ it.locale }, { it.name }))
                    readiness.value = 1
                } else readiness.value = -1
            }
        }
    }

    suspend fun awaitReady(): Boolean = withTimeoutOrNull(10000) { readiness.first { it != 0 } == 1 } ?: false
    fun setLanguage(locale: Locale): Boolean {
        val engine = tts ?: return false
        val result = engine.setLanguage(locale)
        return result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
    }
    fun selectVoice(name: String) {
        if (name.isBlank()) return
        val selected = tts?.voices?.firstOrNull { it.name == name }
        // An English preset must not override Bengali after language selection.
        if (selected != null && selected.locale.language == tts?.language?.language) tts?.voice = selected
    }
    fun setStyle(id: String) {
        val style = VoiceStyles.byId(id)
        tts?.setPitch(style.pitch)
        tts?.setSpeechRate(style.rate)
    }

    fun speak(text: String, onStart: (() -> Unit)? = null, onDone: (() -> Unit)? = null, onError: (() -> Unit)? = null) {
        val engine = tts
        if (readiness.value != 1 || engine == null) { if (onError != null) onError() else onDone?.invoke(); return }
        val chunks = SpeechChunks.split(text.replace(Regex("[#*_`>\\[\\](){}|]"), " "), minOf(TextToSpeech.getMaxSpeechInputLength() - 1, 3500))
        if (chunks.isEmpty()) { onDone?.invoke(); return }
        val token = generation.incrementAndGet()
        val completed = AtomicBoolean(false)
        val last = "$token:${chunks.lastIndex}"
        fun fail() {
            if (generation.get() == token && completed.compareAndSet(false, true)) {
                engine.stop()
                if (onError != null) onError() else onDone?.invoke()
            }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { if (generation.get() == token && id == "$token:0") onStart?.invoke() }
            override fun onDone(id: String?) {
                if (generation.get() == token && id == last && completed.compareAndSet(false, true)) onDone?.invoke()
            }
            override fun onError(id: String?) { if (id?.startsWith("$token:") == true) fail() }
        })
        for ((i, chunk) in chunks.withIndex()) {
            if (engine.speak(chunk, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$token:$i") != TextToSpeech.SUCCESS) { fail(); break }
        }
    }

    fun stop() { generation.incrementAndGet(); try { tts?.stop() } catch (_: Exception) {} }
    fun shutdown() { stop(); try { tts?.shutdown() } catch (_: Exception) {}; tts = null; readiness.value = -1 }
}
