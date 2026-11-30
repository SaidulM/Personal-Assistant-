package com.personalassistant.data.connections

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Explicit read-only requests only. Tokens are never logged or sent to the AI provider. */
class ConnectionClient(
    private val githubBase: String = "https://github.com/",
    private val githubApi: String = "https://api.github.com/",
    private val googleApi: String = "https://www.googleapis.com/",
    private val sheetsApi: String = "https://sheets.googleapis.com/"
) {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(25, TimeUnit.SECONDS).build()
    data class DeviceCode(val code: String, val userCode: String, val expiresSeconds: Int, val intervalSeconds: Int)
    sealed class PollResult {
        data class Authorized(val token: String) : PollResult()
        data object Pending : PollResult()
        data object SlowDown : PollResult()
        data class Failed(val reason: String) : PollResult()
    }
    private fun url(base: String, vararg path: String) = base.toHttpUrl().newBuilder().apply { path.forEach { addPathSegment(it) } }
    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Service returned HTTP ${response.code}. Check access and try again.")
            val body = response.body ?: throw IllegalStateException("Empty service response")
            if ((body.contentLength()) > 1_000_000) throw IllegalStateException("Service response too large")
            body.source().use { source ->
                source.request(1_000_001)
                if (source.buffer.size > 1_000_000) throw IllegalStateException("Service response too large")
                source.readUtf8()
            }
        }
    }
    private fun post(url: String, body: FormBody) = Request.Builder().url(url).header("Accept", "application/json").post(body).build()
    suspend fun beginGithub(clientId: String): DeviceCode {
        require(clientId.matches(Regex("[A-Za-z0-9_]{5,100}"))) { "Enter a valid GitHub OAuth App client ID (not a secret)." }
        val body = FormBody.Builder().add("client_id", clientId).add("scope", "read:user").build()
        val data = JsonParser.parseString(execute(post(url(githubBase, "login", "device", "code").build().toString(), body))).asJsonObject
        if (!data.has("device_code")) throw IllegalStateException("GitHub device flow unavailable; enable it for this OAuth App.")
        return DeviceCode(data["device_code"].asString, data["user_code"].asString,
            data["expires_in"].asInt.coerceIn(1, 1800), data["interval"].asInt.coerceIn(5, 60))
    }
    suspend fun pollGithub(clientId: String, deviceCode: String): PollResult {
        val body = FormBody.Builder().add("client_id", clientId).add("device_code", deviceCode)
            .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code").build()
        val data = JsonParser.parseString(execute(post(url(githubBase, "login", "oauth", "access_token").build().toString(), body))).asJsonObject
        if (data.has("access_token")) return PollResult.Authorized(data["access_token"].asString)
        return when (data.get("error")?.asString) {
            "authorization_pending" -> PollResult.Pending
            "slow_down" -> PollResult.SlowDown
            "access_denied" -> PollResult.Failed("Authorization was declined.")
            "expired_token" -> PollResult.Failed("Code expired. Start again.")
            else -> PollResult.Failed("GitHub authorization failed. Check the client ID and device-flow settings.")
        }
    }
    private suspend fun get(url: String, token: String): String {
        val req = Request.Builder().url(url).header("Accept", "application/json")
            .header("Authorization", "Bearer $token").build()
        return execute(req)
    }
    suspend fun githubRepos(token: String): String {
        val u = url(githubApi, "user", "repos").addQueryParameter("type", "owner")
            .addQueryParameter("sort", "updated").addQueryParameter("per_page", "20").build()
        val items = JsonParser.parseString(get(u.toString(), token)).asJsonArray
        return items.joinToString("\n") { item ->
            val obj = item.asJsonObject
            "${obj.get("full_name")?.asString.orEmpty()} — ${obj.get("html_url")?.asString.orEmpty()}"
        }.take(12000).ifBlank { "No accessible repositories found." }
    }
    suspend fun driveFiles(token: String, sheetsOnly: Boolean): String {
        val u = url(googleApi, "drive", "v3", "files")
            .addQueryParameter("pageSize", "20").addQueryParameter("fields", "files(id,name,mimeType,webViewLink)")
            .addQueryParameter("q", if (sheetsOnly) "trashed = false and mimeType = 'application/vnd.google-apps.spreadsheet'" else "trashed = false")
            .build()
        val items = JsonParser.parseString(get(u.toString(), token)).asJsonObject.getAsJsonArray("files")
        return items.joinToString("\n") { item ->
            val obj = item.asJsonObject
            "${obj.get("name")?.asString.orEmpty()} | ID: ${obj.get("id")?.asString.orEmpty()} | ${obj.get("webViewLink")?.asString.orEmpty()}"
        }.take(12000).ifBlank { "No accessible files found." }
    }
    suspend fun sheetValues(token: String, spreadsheetId: String, range: String): String {
        require(spreadsheetId.matches(Regex("[A-Za-z0-9_-]{10,200}"))) { "Enter a spreadsheet ID, not a URL." }
        require(range.isNotBlank() && range.length <= 100) { "Enter a valid cell range." }
        val u = url(sheetsApi, "v4", "spreadsheets", spreadsheetId, "values", range).build()
        val obj = JsonParser.parseString(get(u.toString(), token)).asJsonObject
        val rows = obj.getAsJsonArray("values") ?: return "No values in this range."
        return rows.take(100).joinToString("\n") { row -> row.asJsonArray.take(30).joinToString("\t") { it.asString.take(500) } }
            .take(12000).ifBlank { "No values in this range." }
    }
}
