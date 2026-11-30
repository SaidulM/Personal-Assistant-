package com.personalassistant.data.speech

import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Sherpa-ONNX + Bengali Zipformer2. The WAV bytes are processed entirely on-device. */
class OfflineBanglaTranscriber(private val installer: BanglaModelInstaller) {
    fun isReady(): Boolean = installer.isReady()
    private val lock = Mutex()
    private var recognizer: OnlineRecognizer? = null
    suspend fun transcribe(wav: ByteArray): String = withContext(Dispatchers.Default) {
        lock.withLock {
            check(installer.isReady()) { "Download the free Bengali speech model from Speech settings first." }
            require(wav.size >= 44 && (wav.size - 44) % 2 == 0) { "Invalid microphone audio." }
            val engine = recognizer ?: try {
                val dir = installer.modelDir
                OnlineRecognizer(assetManager = null, config = OnlineRecognizerConfig(modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = File(dir, "encoder.onnx").absolutePath,
                        decoder = File(dir, "decoder.onnx").absolutePath,
                        joiner = File(dir, "joiner.onnx").absolutePath),
                    tokens = File(dir, "tokens.txt").absolutePath, numThreads = 2, provider = "cpu", modelType = "zipformer2"
                ))).also { recognizer = it }
            } catch (_: LinkageError) { throw IllegalStateException("This device does not support the offline speech engine.") }
            val stream = engine.createStream()
            try {
                val pcm = ByteBuffer.wrap(wav, 44, wav.size - 44).order(ByteOrder.LITTLE_ENDIAN)
                // Feed small chunks and drain regularly to preserve responsiveness to Stop.
                while (pcm.remaining() >= 2) {
                    currentCoroutineContext().ensureActive()
                    val samples = FloatArray(minOf(3200, pcm.remaining() / 2)) { pcm.short / 32768f }
                    stream.acceptWaveform(samples, 16000)
                    while (engine.isReady(stream)) { currentCoroutineContext().ensureActive(); engine.decode(stream) }
                }
                stream.acceptWaveform(FloatArray(8000), 16000)
                stream.inputFinished()
                while (engine.isReady(stream)) { currentCoroutineContext().ensureActive(); engine.decode(stream) }
                engine.getResult(stream).text.trim()
            } finally { stream.release() }
        }
    }
}
