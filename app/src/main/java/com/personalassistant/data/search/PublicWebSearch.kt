package com.personalassistant.data.search

import com.personalassistant.data.api.ProviderException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object SearchIntent {
    private val english = Regex("\\b(search|look up|lookup|browse|latest|current news)\\b", RegexOption.IGNORE_CASE)
    private val bengali = listOf("সার্চ", "খুঁজে", "খুঁজুন", "খোঁজ", "অনুসন্ধান", "সাম্প্রতিক", "আজকের খবর")
    fun requested(text: String): Boolean = english.containsMatchIn(text) || bengali.any { text.contains(it) }
}

/** Best-effort public HTML search. Results may break or be blocked; never bypass verification. */
class PublicWebSearch(private val urls: Map<String, String> = DEFAULT_URLS) {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()

    suspend fun search(query: String, preferred: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val q = query.trim().take(400)
        if (q.isBlank()) throw ProviderException("Enter a question for search.", retryable = false)
        val order = (listOf(preferred) + listOf("duckduckgo", "brave", "google")).distinct().filter { it in urls }
        for (engine in order) {
            try {
                val base = urls.getValue(engine).toHttpUrl()
                val url = base.newBuilder().addQueryParameter("q", q).build()
                val request = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) PersonalAssistant/2.6")
                    .header("Accept", "text/html").build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful || response.body == null) return@use
                    val stream = response.body!!.byteStream()
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (output.size() <= 1_000_000) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                    if (output.size() > 1_000_000) return@use
                    val parsed = parse(engine, output.toString("UTF-8"), base.toString())
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { /* Try the next public engine, without credentials. */ }
        }
        throw ProviderException("Search was blocked or returned no usable results. Try again later; no web answer was generated.", retryable = false)
    }

    companion object {
        val DEFAULT_URLS = mapOf(
            "duckduckgo" to "https://html.duckduckgo.com/html/",
            "google" to "https://www.google.com/search",
            "brave" to "https://search.brave.com/search"
        )

        fun parse(engine: String, html: String, baseUrl: String): List<SearchResult> {
            val document = Jsoup.parse(html, baseUrl)
            val elements = when (engine) {
                "duckduckgo" -> document.select(".result")
                "brave" -> document.select(".snippet, [data-type=web]")
                "google" -> document.select("div.g, div.MjjYud")
                else -> return emptyList()
            }
            return elements.mapNotNull { element ->
                val link = when (engine) {
                    "duckduckgo" -> element.selectFirst("a.result__a[href]")
                    "brave" -> element.selectFirst("a[href]:has(h2), a[href]:has(h3), a.result-header[href]")
                    else -> element.selectFirst("a[href]:has(h3)")
                } ?: return@mapNotNull null
                val raw = link.absUrl("href").toHttpUrlOrNull() ?: return@mapNotNull null
                val redirected = if (raw.host.endsWith("duckduckgo.com") && raw.encodedPath.startsWith("/l/")) raw.queryParameter("uddg")
                    else if (raw.host.endsWith("google.com") && raw.encodedPath == "/url") raw.queryParameter("q") ?: raw.queryParameter("url") else null
                val target = (redirected ?: raw.toString()).toHttpUrlOrNull() ?: return@mapNotNull null
                if (target.scheme != "https" || target.username.isNotEmpty() || target.password.isNotEmpty() ||
                    listOf("duckduckgo.com", "google.com", "search.brave.com").any { target.host == it || target.host.endsWith(".$it") }) return@mapNotNull null
                val title = (link.selectFirst("h2,h3")?.text() ?: link.text()).trim().take(200)
                if (title.isBlank()) return@mapNotNull null
                val snippet = (element.selectFirst(".result__snippet, .snippet-description, .description, .VwiC3b")?.text()
                    ?: element.text().removePrefix(title)).trim().take(1000)
                SearchResult(title, target.toString(), snippet)
            }.distinctBy { it.url }.take(5)
        }
    }
}
