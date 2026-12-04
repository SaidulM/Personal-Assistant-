package com.personalassistant.ui.voice

import com.google.gson.JsonParser
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Opt-in upload to Groq Whisper; never sent to the text model as audio. */
class GroqTranscriber(private val endpoint: String = "https://api.groq.com/openai/v1/audio/transcriptions") {
    private val http = OkHttpClient.Builder().callTimeout(45, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    suspend fun transcribe(key: String, wave: ByteArray, languageTag: String): String = suspendCancellableCoroutine { cont ->
        val language = languageTag.substringBefore('-').lowercase().takeIf { it.matches(Regex("[a-z]{2}")) } ?: "bn"
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", "whisper-large-v3")
            .addFormDataPart("language", language)
            .addFormDataPart("response_format", "json")
            .addFormDataPart("file", "voice.wav", wave.toRequestBody("audio/wav".toMediaType())).build()
        val request = Request.Builder().url(endpoint).header("Authorization", "Bearer $key").post(body).build()
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(IllegalStateException("Speech transcription network error. Check internet and try again."))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!cont.isActive) return
                    if (!it.isSuccessful) { cont.resumeWithException(IllegalStateException("Groq speech transcription failed (HTTP ${it.code}). Check speech access, quota and key.")); return }
                    try {
                        val responseBody = it.body ?: throw IllegalStateException("Empty response")
                        val source = responseBody.source()
                        source.request(131073)
                        if (source.buffer.size > 131072) throw IllegalStateException("Response too large")
                        val text = JsonParser.parseString(source.readUtf8()).asJsonObject.get("text")?.asString?.trim().orEmpty()
                        cont.resume(text)
                    } catch (_: Exception) { if (cont.isActive) cont.resumeWithException(IllegalStateException("Invalid speech transcription response.")) }
                }
            }
        })
    }
}
