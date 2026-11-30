package com.personalassistant.ui.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Fixed-size PCM frames and simple silence detection. No audio is written to disk. */
class VoiceActivityGate(private val threshold: Double = 550.0) {
    var speechFrames = 0; private set
    var quietFrames = 0; private set
    var started = false; private set
    fun feed(samples: ShortArray, length: Int): Boolean {
        if (length <= 0) return false
        var sum = 0.0
        for (i in 0 until length) sum += samples[i].toDouble() * samples[i].toDouble()
        val loud = sqrt(sum / length) >= threshold
        if (!started) {
            speechFrames = if (loud) speechFrames + 1 else 0
            if (speechFrames >= 3) started = true
        } else {
            quietFrames = if (loud) 0 else quietFrames + 1
        }
        return started && quietFrames >= 12
    }
}

object PcmWave {
    fun encode(pcm: ByteArray, sampleRate: Int = 16000): ByteArray {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + pcm.size); h.put("WAVEfmt ".toByteArray())
        h.putInt(16); h.putShort(1); h.putShort(1); h.putInt(sampleRate); h.putInt(sampleRate * 2)
        h.putShort(2); h.putShort(16); h.put("data".toByteArray()); h.putInt(pcm.size)
        return h.array() + pcm
    }
}

class VoiceCapture {
    /** Returns null after 15 seconds of silence. One utterance is limited to 25 seconds. */
    @SuppressLint("MissingPermission")
    suspend fun capture(onLevel: (Float) -> Unit): ByteArray? = withContext(Dispatchers.IO) {
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) throw IllegalStateException("Microphone audio format is unavailable on this device.")
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
        if (recorder.state != AudioRecord.STATE_INITIALIZED) { recorder.release(); throw IllegalStateException("Could not initialize the microphone.") }
        try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("Microphone could not start. Check permission and other apps.")
            val gate = VoiceActivityGate()
            val buffer = ShortArray(1600) // 100ms at 16kHz
            val prefix = ArrayDeque<ByteArray>()
            val captured = ByteArrayOutputStream()
            var frames = 0
            while (frames < 250) {
                currentCoroutineContext().ensureActive()
                val n = recorder.read(buffer, 0, buffer.size)
                if (n <= 0) throw IllegalStateException("Microphone read failed. Close other microphone apps and try again.")
                val bytes = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                var peak = 0
                for (i in 0 until n) { bytes.putShort(buffer[i]); peak = maxOf(peak, kotlin.math.abs(buffer[i].toInt())) }
                onLevel((peak / 12000f).coerceIn(0f, 1f))
                val wasStarted = gate.started
                val done = gate.feed(buffer, n)
                if (!wasStarted) {
                    prefix.addLast(bytes.array())
                    while (prefix.size > 6) prefix.removeFirst()
                    if (gate.started) prefix.forEach { captured.write(it) }
                } else captured.write(bytes.array())
                frames++
                if (!gate.started && frames >= 150) return@withContext null
                if (done) break
            }
            if (!gate.started) null else PcmWave.encode(captured.toByteArray())
        } finally {
            try { recorder.stop() } catch (_: Exception) { }
            recorder.release()
        }
    }
}
