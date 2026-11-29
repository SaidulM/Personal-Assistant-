package com.personalassistant.ui.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Optional read-aloud for assistant replies (TextToSpeech). */
class Speaker(context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.setSpeechRate(1.0f)
                ready = true
            }
        }
    }

    fun speak(text: String) {
        if (!ready) return
        // Strip markdown-ish characters so TTS sounds natural.
        val clean = text.replace(Regex("[#*_`>\\[\\](){}|]"), " ")
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "assistant")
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
