package com.personalassistant.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.personalassistant.data.connections.ConnectionClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Read-only, user-initiated connection tools. Nothing is automatically sent to the model. */
@Composable
fun ConnectionsScreen() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val client = remember { ConnectionClient() }
    var githubId by remember { mutableStateOf("") }
    var githubToken by remember { mutableStateOf<String?>(null) }
    var googleToken by remember { mutableStateOf<String?>(null) }
    var deviceCode by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var sheetId by remember { mutableStateOf("") }
    var range by remember { mutableStateOf("A1:D20") }
    val google = remember(context) { Identity.getAuthorizationClient(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        try {
            googleToken = google.getAuthorizationResultFromIntent(result.data).accessToken
            status = if (googleToken != null) "Google authorized for this screen session." else "Google did not return an access token."
        } catch (_: Exception) { status = "Google authorization cancelled or failed. Check Play Services and OAuth setup." }
    }
    fun openBrowser(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { status = "No browser available." }
    }
    fun task(action: suspend () -> String) {
        if (busy) return
        job = scope.launch {
            busy = true
            try { output = action(); status = "Done. Copy only what you want to share with the assistant." }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "Connection failed. Check internet and permissions." }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Connections", style = MaterialTheme.typography.headlineSmall)
        Text("Read-only tools, started by you. Results are not sent to AI unless you copy and paste them into chat. Tokens stay in memory only and are removed when this screen closes or the process stops.", style = MaterialTheme.typography.bodySmall)
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Google Drive & Sheets", style = MaterialTheme.typography.titleMedium)
            Text("Needs Google Play Services and a Google Cloud OAuth Android client registered for this package and signing certificate. Requests Drive metadata and Sheets read-only access; Google may require verification.", style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy, onClick = {
                val request = AuthorizationRequest.builder().setRequestedScopes(listOf(
                    Scope("https://www.googleapis.com/auth/drive.metadata.readonly"),
                    Scope("https://www.googleapis.com/auth/spreadsheets.readonly")
                )).build()
                google.authorize(request).addOnSuccessListener { result ->
                    if (result.hasResolution()) {
                        val pending = result.pendingIntent
                        if (pending == null) status = "Google authorization unavailable."
                        else try { launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build()) }
                        catch (_: Exception) { status = "Could not open Google authorization." }
                    } else {
                        googleToken = result.accessToken
                        status = if (googleToken != null) "Google authorized for this screen session." else "Google did not return an access token."
                    }
                }.addOnFailureListener { status = "Google authorization failed. Check OAuth setup and Play Services." }
            }) { Text(if (googleToken == null) "Authorize Google" else "Reauthorize Google") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = googleToken != null && !busy, onClick = { googleToken?.let { token -> task { client.driveFiles(token, false) } } }) { Text("List Drive") }
                OutlinedButton(enabled = googleToken != null && !busy, onClick = { googleToken?.let { token -> task { client.driveFiles(token, true) } } }) { Text("List Sheets") }
            }
            OutlinedTextField(sheetId, { sheetId = it }, label = { Text("Spreadsheet ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(range, { range = it }, label = { Text("Range, e.g. A1:D20") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(enabled = googleToken != null && !busy, onClick = { googleToken?.let { token -> task { client.sheetValues(token, sheetId.trim(), range.trim()) } } }) { Text("Read cells") }
            TextButton(onClick = { googleToken = null; output = ""; status = "Local Google session cleared. Revoke access in your Google account if desired." }) { Text("Clear Google session") }
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("GitHub", style = MaterialTheme.typography.titleMedium)
            Text("Create a GitHub OAuth App and enable Device Flow, then enter its public client ID. Do not enter a client secret, password or token. Only read:user is requested.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(githubId, { githubId = it }, label = { Text("OAuth App client ID (public)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(enabled = !busy, onClick = {
                job = scope.launch {
                    busy = true
                    try {
                        val id = githubId.trim()
                        val code = client.beginGithub(id)
                        deviceCode = code.userCode
                        status = "Open GitHub and enter the code below. Waiting for authorization…"
                        val deadline = SystemClock.elapsedRealtime() + code.expiresSeconds * 1000L
                        var interval = code.intervalSeconds
                        var finished = false
                        while (!finished && SystemClock.elapsedRealtime() < deadline) {
                            delay(interval * 1000L)
                            if (SystemClock.elapsedRealtime() >= deadline) break
                            when (val poll = client.pollGithub(id, code.code)) {
                                is ConnectionClient.PollResult.Authorized -> { githubToken = poll.token; status = "GitHub authorized for this screen session."; finished = true }
                                is ConnectionClient.PollResult.Failed -> { status = poll.reason; finished = true }
                                ConnectionClient.PollResult.Pending -> Unit
                                ConnectionClient.PollResult.SlowDown -> interval += 5
                            }
                        }
                        if (!finished) status = "GitHub code expired. Start again."
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { status = e.message ?: "GitHub connection failed." }
                    finally { deviceCode = ""; busy = false }
                }
            }) { Text("Start GitHub device authorization") }
            if (deviceCode.isNotBlank()) {
                Text("Code: $deviceCode")
                OutlinedButton(onClick = { openBrowser("https://github.com/login/device") }) { Text("Open GitHub authorization") }
            }
            OutlinedButton(enabled = githubToken != null && !busy, onClick = { githubToken?.let { token -> task { client.githubRepos(token) } } }) { Text("List accessible repositories") }
            TextButton(onClick = { job?.cancel(); githubToken = null; deviceCode = ""; output = ""; status = "Local GitHub session cleared. Revoke access on GitHub if desired." }) { Text("Clear GitHub session") }
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
            Text("Canva", style = MaterialTheme.typography.titleMedium)
            Text("Not connected: Canva requires a registered confidential OAuth integration and a secure backend. No Canva authorization or API actions are available in this build.", style = MaterialTheme.typography.bodySmall)
        } }
        if (busy) TextButton(onClick = { job?.cancel(); status = "Cancelled." }) { Text("Cancel") }
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium)
        if (output.isNotBlank()) {
            Text(output, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(output)); status = "Copied. Paste into chat only if you want to send it to the AI provider." }) { Text("Copy result") }
        }
    }
}
