package com.personalassistant.data.translate

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Free translation via the MyMemory API (no key required).
 * Used for the Bengali <-> English pipeline: the user's Bengali message is
 * translated to English before it reaches the AI (many models reason better
 * in English), and the English reply is translated back to Bengali for
 * display. If translation is unavailable (offline), the original text is
 * returned unchanged so chat still works.
 */
class Translator {

    private val gson = Gson()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /**
     * Translates [text] from [from] to [to] (ISO codes like "bn", "en").
     * Returns the original text on any failure.
     */
    suspend fun translate(text: String, from: String, to: String): String =
        withContext(Dispatchers.IO) {
            val trimmed = text.trim()
            if (trimmed.isEmpty() || from == to) return@withContext text
            try {
                val q = URLEncoder.encode(trimmed, "UTF-8")
                val url = "https://api.mymemory.translated.net/get?q=$q&langpair=$from|$to"
                val request = Request.Builder().url(url).get().build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext text
                    val body = response.body?.string() ?: return@withContext text
                    val obj = gson.fromJson(body, JsonObject::class.java)
                    if (obj.get("responseStatus")?.asInt != 200) return@withContext text
                    val translated = obj.getAsJsonObject("responseData")
                        ?.get("translatedText")
                        ?.takeIf { !it.isJsonNull }
                        ?.asString
                    if (translated.isNullOrBlank()) text else translated
                }
            } catch (_: Exception) {
                text
            }
        }

    /** Very small heuristic: does this text contain Bengali characters? */
    fun containsBengali(text: String): Boolean =
        text.any { it in '\u0980'..'\u09FF' }
}
