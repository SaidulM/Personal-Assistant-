package com.personalassistant.data.search

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.personalassistant.data.api.ProviderException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class SearchResult(val title: String, val url: String, val snippet: String)

/** Search snippets only; web pages are not fetched, and returned text is untrusted. */
class BraveSearch(private val endpoint: String = "https://api.search.brave.com/res/v1/web/search") {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()
    private val gson = Gson()

    suspend fun search(query: String, key: String): List<SearchResult> = withContext(Dispatchers.IO) {
        if (key.isBlank()) throw ProviderException("Add a Brave Search API key in Settings before using Search.", retryable = false)
        val q = query.trim().take(400)
        if (q.isBlank()) throw ProviderException("Enter a search query.", retryable = false)
        try {
            val url = endpoint.toHttpUrl().newBuilder().addQueryParameter("q", q).addQueryParameter("count", "5").build()
            val request = Request.Builder().url(url).header("X-Subscription-Token", key).header("Accept", "application/json").build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw ProviderException("Web search failed (HTTP ${response.code}). Check the Brave key, plan and quota.", response.code, retryable = false)
                val obj = gson.fromJson(response.body?.string().orEmpty(), JsonObject::class.java)
                val results = obj?.getAsJsonObject("web")?.getAsJsonArray("results")
                    ?: throw ProviderException("No web search results were returned.", retryable = false)
                results.mapNotNull { entry ->
                    if (!entry.isJsonObject) return@mapNotNull null
                    val item = entry.asJsonObject
                    val urlText = item.get("url")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    val parsed = try { urlText.toHttpUrl() } catch (_: Exception) { null }
                    if (parsed == null || parsed.scheme != "https" || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return@mapNotNull null
                    val title = item.get("title")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().take(200)
                    val description = item.get("description")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().take(1000)
                    SearchResult(title, parsed.toString(), description)
                }.take(5).also { if (it.isEmpty()) throw ProviderException("No usable HTTPS search results were returned.", retryable = false) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: ProviderException) { throw e }
        catch (_: Exception) { throw ProviderException("Web search failed. Check your connection and try again.", retryable = false) }
    }
}
