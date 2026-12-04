package com.personalassistant.data.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** User-initiated install of a pinned, Apache-2.0 Bengali speech model. */
class BanglaModelInstaller(private val context: Context) {
    companion object {
        const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09.tar.bz2"
        const val SIZE = 87289525L
        const val SHA256 = "1bc89d81ee33ba7ddef8454736aeeb55e3cc1593274272485c6da342202b4b18"
        const val ROOT = "sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09"
        val FILES = setOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")
    }
    private val parent get() = File(context.noBackupFilesDir, "speech")
    val modelDir get() = File(parent, "bn-2026-02-09")
    fun isReady() = FILES.all { File(modelDir, it).isFile && File(modelDir, it).length() > 0 }
    suspend fun install(onProgress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        if (isReady()) return@withContext
        parent.mkdirs()
        val archive = File(context.cacheDir, "bn-speech-model.download")
        val staging = File(parent, "bn-staging")
        staging.deleteRecursively(); staging.mkdirs()
        try {
            val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.MINUTES).connectTimeout(30, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
            val request = Request.Builder().url(URL).build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Download failed (HTTP ${response.code})." }
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                response.body?.byteStream()?.use { input ->
                    archive.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf); if (n < 0) break
                            total += n; check(total <= SIZE) { "Model download exceeds expected size." }
                            digest.update(buf, 0, n); output.write(buf, 0, n)
                            onProgress((total * 90 / SIZE).toInt())
                        }
                    }
                } ?: error("Empty download response.")
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                check(total == SIZE && hash == SHA256) { "Model checksum verification failed." }
            }
            val found = mutableSetOf<String>()
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = tar.nextTarEntry ?: break
                    val name = entry.name.removePrefix("./")
                    val allowed = FILES.firstOrNull { name == "$ROOT/$it" }
                    if (allowed != null) {
                        check(entry.isFile && entry.size in 1..150_000_000 && found.add(allowed)) { "Invalid model archive." }
                        File(staging, allowed).outputStream().use { output ->
                            val buf = ByteArray(65536)
                            while (true) { currentCoroutineContext().ensureActive(); val n = tar.read(buf); if (n < 0) break; output.write(buf, 0, n) }
                        }
                    }
                }
            }
            check(found == FILES) { "Downloaded archive is missing model files." }
            if (modelDir.exists()) check(modelDir.deleteRecursively()) { "Could not replace old model." }
            check(staging.renameTo(modelDir)) { "Could not install the model." }
            onProgress(100)
        } finally { archive.delete(); staging.deleteRecursively() }
    }
}
