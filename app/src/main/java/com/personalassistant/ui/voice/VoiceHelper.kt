package com.personalassistant.ui.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * On-device speech-to-text using Android's SpeechRecognizer.
 *
 *  - The recognition language is configurable (Bengali "bn-IN", English, ...)
 *    so Bengali speech transcribes correctly.
 *  - [onLevel] reports the live microphone RMS level (0..1) so the live
 *    voice UI can animate its sound bars while the user speaks.
 *  - Partial results are reported so the transcript can be shown live.
 */
class VoiceHelper(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        languageTag: String = Locale.getDefault().toLanguageTag(),
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
        onPartial: ((String) -> Unit)? = null,
        onLevel: ((Float) -> Unit)? = null
    ) {
        stop()
        if (!isAvailable()) {
            onError("Speech recognition is not available on this device.")
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        val rec = try { SpeechRecognizer.createSpeechRecognizer(context) } catch (_: Exception) {
            onError("Could not start the speech service. Enable an Android speech recognition service or choose Groq Whisper in Settings.")
            return
        }
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                if (recognizer !== rec) return
                // Map roughly -2..10 dB to 0..1.
                val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onLevel?.invoke(level)
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                if (recognizer !== rec) return
                onError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Try again."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
                        SpeechRecognizer.ERROR_NETWORK -> "Network error while transcribing."
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout while transcribing."
                        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio failed. Check permission and close other microphone apps."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service is busy. Close other microphone apps, then resume."
                        10 -> "Speech service rate limit reached. Wait before resuming."
                        11 -> "Speech service disconnected. Check Android speech service settings."
                        12 -> "This Android speech service does not support $languageTag. Select another speech service or Groq Whisper."
                        13 -> "Speech language $languageTag is unavailable. Install its language pack in Android speech settings or select Groq Whisper."
                        else -> "Speech service error ($error). Check speech settings, language and internet, then resume."
                    }
                )
            }
            override fun onResults(results: Bundle?) {
                if (recognizer !== rec) return
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) onResult(text)
                else onError("Didn't catch that. Try again.")
            }
            override fun onPartialResults(partialResults: Bundle?) {
                if (recognizer !== rec) return
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                matches?.firstOrNull()?.let { onPartial?.invoke(it) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            onError("Could not start the microphone.")
        }
    }

    fun stop() {
        val previous = recognizer
        recognizer = null
        try {
            previous?.cancel()
            previous?.destroy()
        } catch (_: Exception) {
        }
    }
}
