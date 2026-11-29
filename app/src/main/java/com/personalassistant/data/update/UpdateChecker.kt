package com.personalassistant.data.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class AppRelease(
    val version: String,
    val tag: String,
    val apkUrl: String,
    val notes: String
)

/**
 * Checks GitHub Releases for a newer build of the app and downloads it.
 * The user asked for a popup when an update exists; the APK is downloaded
 * with DownloadManager and the system installer is launched (the user still
 * has to tap "Install" once — Android requires that confirmation).
 */
class UpdateChecker(private val context: Context) {

    private val gson = Gson()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    companion object {
        const val REPO = "SaidulM/Personal-Assistant-"
        const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    }

    /** Returns the latest release if it is newer than [currentVersion]. */
    suspend fun checkForUpdate(currentVersion: String): AppRelease? =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(LATEST_API)
                    .header("Accept", "application/vnd.github+json")
                    .get()
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val body = response.body?.string() ?: return@withContext null
                    val obj = gson.fromJson(body, JsonObject::class.java)
                    val tag = obj.get("tag_name")?.asString ?: return@withContext null
                    val version = tag.trimStart('v', 'V')
                    if (!isNewer(version, currentVersion)) return@withContext null

                    val notes = obj.get("body")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    var apkUrl: String? = null
                    obj.getAsJsonArray("assets")?.forEach { asset ->
                        val a = asset.asJsonObject
                        val name = a.get("name")?.asString ?: ""
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.get("browser_download_url")?.asString
                        }
                    }
                    if (apkUrl == null) return@withContext null
                    AppRelease(version, tag, apkUrl!!, notes)
                }
            } catch (_: Exception) {
                null
            }
        }

    /** Downloads the APK to the public Downloads folder. */
    fun downloadApk(release: AppRelease): Long {
        val request = DownloadManager.Request(Uri.parse(release.apkUrl))
            .setTitle("Personal Assistant ${release.version}")
            .setDescription("App update — tap the notification when ready to install.")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "personal-assistant-${release.version}.apk")
            .setMimeType("application/vnd.android.package-archive")
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return manager.enqueue(request)
    }

    /** Opens the system installer for a finished download. */
    fun installApk(downloadId: Long) {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val apkUri = manager.getUriForDownloadedFile(downloadId) ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun isNewer(candidate: String, current: String): Boolean {
        if (!candidate.matches(Regex("[0-9]+(\\.[0-9]+)*"))) return false
        val c = candidate.split(".").mapNotNull { it.toIntOrNull() }
        val cur = current.split(".").mapNotNull { it.toIntOrNull() }
        if (c.isEmpty() || cur.isEmpty()) return false
        val len = maxOf(c.size, cur.size)
        for (i in 0 until len) {
            val a = c.getOrElse(i) { 0 }
            val b = cur.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}
