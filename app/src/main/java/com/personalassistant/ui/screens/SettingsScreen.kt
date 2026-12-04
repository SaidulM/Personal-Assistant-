package com.personalassistant.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.util.Locale
import com.personalassistant.ui.voice.VoiceStyles
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.layout.heightIn
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.ui.viewmodels.SettingsViewModel

private data class LangOption(val code: String, val label: String)

private val uiLanguages = listOf(
    LangOption("en", "English"),
    LangOption("bn", "বাংলা (Bengali)")
)

private val chatLanguages = listOf(
    LangOption("auto", "Auto (detect)"),
    LangOption("en", "English"),
    LangOption("bn", "বাংলা (Bengali)")
)

private val sttLanguages = listOf(
    LangOption("bn-IN", "বাংলা (Bengali)"),
    LangOption("en-IN", "English (India)"),
    LangOption("en-US", "English (US)"),
    LangOption("hi-IN", "हिन्दी (Hindi)")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onProviders: () -> Unit, onMemory: () -> Unit, voiceBusy: Boolean = false) {
    val app = remember { PersonalAssistantApp.instance() }
    val viewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.factory(
            app.container.prefs,
            app.container.keyStore,
            app.container.search
        )
    )
    val state by viewModel.state.collectAsState()
    val voices by app.container.speaker.voices.collectAsState()
    val selectedVoice by app.container.prefs.voiceName.collectAsState(initial = "")
    val selectedStyle by app.container.prefs.voiceStyle.collectAsState(initial = "natural")
    val searchEngine by app.container.prefs.searchEngine.collectAsState(initial = "duckduckgo")
    val autoSearch by app.container.prefs.autoSearch.collectAsState(initial = true)
    val liveTranscriber by app.container.prefs.liveTranscriber.collectAsState(initial = "android")
    var confirmGroqAudio by remember { mutableStateOf(false) }
    var confirmOfflineDownload by remember { mutableStateOf(false) }
    var offlineInstalled by remember { mutableStateOf(app.container.banglaModel.isReady()) }
    val downloadFlow = remember { kotlinx.coroutines.flow.MutableStateFlow(-1) }
    val downloadProgress by downloadFlow.collectAsState()
    var downloadError by remember { mutableStateOf("") }
    val autoMemorySummary by app.container.prefs.autoMemorySummary.collectAsState(initial = false)
    val voiceScope = androidx.compose.runtime.rememberCoroutineScope()
    var voiceStatus by remember { mutableStateOf("") }
    var showVoices by remember { mutableStateOf(false) }
    var nameDraft by remember(state.agentName) { mutableStateOf(state.agentName) }
    var promptDraft by remember(state.systemPrompt) { mutableStateOf(state.systemPrompt) }
    var confirmRemoveKeys by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val wakePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.setWakeWordEnabled(granted)
    }

    if (confirmOfflineDownload) {
        AlertDialog(onDismissRequest = { confirmOfflineDownload = false },
            title = { Text("Download free Bengali speech model?") },
            text = { Text("Downloads approximately 84 MiB from GitHub once and uses about 100 MiB of storage. Bengali speech recognition then runs on this phone without an API key or audio upload. The AI reply still needs a separate text model; speech accuracy and speed depend on the phone.") },
            confirmButton = { TextButton(onClick = {
                confirmOfflineDownload = false
                downloadError = ""
                voiceScope.launch {
                    downloadFlow.value = 0
                    try {
                        app.container.banglaModel.install { downloadFlow.value = it }
                        offlineInstalled = app.container.banglaModel.isReady()
                        app.container.prefs.setSttLanguage("bn-IN")
                        app.container.prefs.setLiveTranscriber("offline_bn")
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { downloadError = e.message ?: "Model download failed. Check internet and storage." }
                    finally { downloadFlow.value = -1 }
                }
            }) { Text("Download") } }, dismissButton = { TextButton(onClick = { confirmOfflineDownload = false }) { Text("Cancel") } })
    }

    if (confirmGroqAudio) {
        AlertDialog(onDismissRequest = { confirmGroqAudio = false },
            title = { Text("Send voice audio to Groq?") },
            text = { Text("Live voice will record each spoken turn and upload it to Groq Whisper for transcription using your saved Groq API key. Audio may incur quota or charges and is governed by Groq's privacy policy. It is not processed by your text model. You can switch back to Android speech recognition here.") },
            confirmButton = { TextButton(onClick = { confirmGroqAudio = false; voiceScope.launch { app.container.prefs.setLiveTranscriber("groq") } }) { Text("Agree") } },
            dismissButton = { TextButton(onClick = { confirmGroqAudio = false }) { Text("Cancel") } })
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Settings") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Configuration", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(onClick = onProviders, modifier = Modifier.fillMaxWidth()) { Text("Providers, keys & fallback order") }
                    OutlinedButton(onClick = onMemory, modifier = Modifier.fillMaxWidth()) { Text("Chat & global memory") }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Automatic AI memory summaries")
                            Text("Off saves API calls. History, saved facts and local retrieval still work. Turn on for periodic AI summaries (extra calls).", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = autoMemorySummary, onCheckedChange = { enabled -> voiceScope.launch { app.container.prefs.setAutoMemorySummary(enabled) } })
                    }
                }
            }
            // ---- Agent name + wake word ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Agent name (wake word)", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = nameDraft,
                            onValueChange = { nameDraft = it },
                            label = { Text("Name") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        TextButton(onClick = { viewModel.setAgentName(nameDraft) }) {
                            Text("Save")
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wake-word listening")
                            Text(
                                "While the chat screen is open and microphone permission is granted, " +
                                    "listen for \"${state.agentName}\". Recognition depends on the device and may need internet. For Bengali speech, use the Bengali spelling of the name.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.wakeWordEnabled,
                            onCheckedChange = { enabled ->
                                if (!enabled) viewModel.setWakeWordEnabled(false)
                                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                                    viewModel.setWakeWordEnabled(true)
                                else wakePermission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Read replies aloud")
                            Text(
                                "Uses text-to-speech to speak the assistant's replies.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.ttsEnabled,
                            onCheckedChange = viewModel::setTtsEnabled
                        )
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Assistant voice", style = MaterialTheme.typography.titleSmall)
                    Text("Choose from the device's installed text-to-speech voices. Languages and network requirements depend on the device.", style = MaterialTheme.typography.bodySmall)
                    Text(if (selectedVoice.isEmpty()) "System default" else selectedVoice, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { showVoices = true }) { Text("Choose device voice") }
                    Text("Voice styles (pitch and speed of the selected device voice)", style = MaterialTheme.typography.labelLarge)
                    VoiceStyles.all.forEach { style ->
                        LanguageRow(style.label, selectedStyle == style.id) { viewModel.setVoiceStyle(style.id) }
                    }
                    if (voiceBusy) Text("Pause live voice before playing a preview.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = !voiceBusy, onClick = {
                        voiceScope.launch {
                            val speaker = app.container.speaker
                            if (!speaker.awaitReady()) voiceStatus = "Text-to-speech is unavailable. Check Android speech settings."
                            else {
                                val bengali = state.sttLanguage.startsWith("bn")
                                speaker.setLanguage(if (bengali) Locale("bn", "IN") else Locale.getDefault())
                                speaker.selectVoice(selectedVoice)
                                speaker.setStyle(selectedStyle)
                                voiceStatus = "Playing voice preview…"
                                speaker.speak(if (bengali) "নমস্কার, আমি আপনার সহকারী। কেমন আছেন?" else "Hello, I am your assistant. How can I help?",
                                    onDone = { voiceScope.launch { voiceStatus = "Preview finished." } }, onError = { voiceScope.launch { voiceStatus = "Voice preview failed; check language and TTS settings." } })
                            }
                        }
                    }) { Text("Preview voice") }
                    if (voiceStatus.isNotBlank()) Text(voiceStatus, style = MaterialTheme.typography.bodySmall)
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Web search", style = MaterialTheme.typography.titleSmall)
                    Text("No API key required. Search requests send your question to a public search engine; if it fails, other listed engines may also receive it. Snippets and links are sent to the AI provider. Public pages may block automated requests or change format.", style = MaterialTheme.typography.bodySmall)
                    listOf("duckduckgo" to "DuckDuckGo", "google" to "Google", "brave" to "Brave").forEach { (id, label) ->
                        LanguageRow(label, searchEngine == id) { viewModel.setSearchEngine(id) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Automatically search when asked to search or find recent news", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = autoSearch, onCheckedChange = viewModel::setAutoSearch)
                    }
                    if (state.searchKeySaved) {
                        Text("An old Brave API key is saved but is not used by public search.", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = viewModel::removeSearchKey) { Text("Remove old search key") }
                    }
                }
            }

            // ---- Languages ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Languages", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))

                    Text("App interface (navigation labels; other screens are in English)", style = MaterialTheme.typography.labelLarge)
                    uiLanguages.forEach { option ->
                        LanguageRow(
                            label = option.label,
                            selected = state.uiLanguage == option.code,
                            onClick = { viewModel.setUiLanguage(option.code) }
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("Chat language", style = MaterialTheme.typography.labelLarge)
                    chatLanguages.forEach { option ->
                        LanguageRow(
                            label = option.label,
                            selected = state.chatLanguage == option.code,
                            onClick = { viewModel.setChatLanguage(option.code) }
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("Live voice transcription", style = MaterialTheme.typography.labelLarge)
                    Text("Free Bengali offline mode runs on this phone. AI replies still need a separate text model. The chat mic uses Android speech recognition.", style = MaterialTheme.typography.bodySmall)
                    LanguageRow(label = if (offlineInstalled) "Free Bengali offline · installed" else "Free Bengali offline · download needed", selected = liveTranscriber == "offline_bn", onClick = {
                        if (downloadProgress < 0) {
                            if (offlineInstalled) voiceScope.launch { app.container.prefs.setSttLanguage("bn-IN"); app.container.prefs.setLiveTranscriber("offline_bn") }
                            else confirmOfflineDownload = true
                        }
                    })
                    if (downloadProgress >= 0) Text("Downloading / installing model: $downloadProgress%. Stay on this screen.", style = MaterialTheme.typography.bodySmall)
                    if (downloadError.isNotBlank()) Text(downloadError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Text("Android mode depends on the phone's speech service; Groq mode sends audio to Groq and needs a saved key.", style = MaterialTheme.typography.bodySmall)
                    LanguageRow(label = "Android speech service", selected = liveTranscriber == "android", onClick = { voiceScope.launch { app.container.prefs.setLiveTranscriber("android") } })
                    LanguageRow(label = "Groq Whisper (audio upload)", selected = liveTranscriber == "groq", onClick = { if (liveTranscriber != "groq") confirmGroqAudio = true })
                    Spacer(Modifier.height(8.dp))
                    Text("Voice language", style = MaterialTheme.typography.labelLarge)
                    sttLanguages.forEach { option ->
                        LanguageRow(
                            label = option.label,
                            selected = state.sttLanguage == option.code,
                            onClick = { viewModel.setSttLanguage(option.code) }
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Translate Bengali ↔ English")
                            Text(
                                "Sends messages and replies to the third-party MyMemory translation service. " +
                                    "Do not enable for sensitive text. Requires internet; the English stream is shown until translation finishes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.translationEnabled,
                            onCheckedChange = viewModel::setTranslationEnabled
                        )
                    }
                }
            }

            // ---- Updates ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-check for updates")
                            Text(
                                "Checks for newer published numeric releases, not preview builds. " +
                                    "Installation requires confirmation and a matching signing key.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.autoUpdateEnabled,
                            onCheckedChange = viewModel::setAutoUpdateEnabled
                        )
                    }
                }
            }

            // ---- Behaviour ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "Creativity (temperature): ${"%.1f".format(state.temperature)}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = state.temperature,
                        onValueChange = viewModel::setTemperature,
                        valueRange = 0f..1.5f
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("System prompt", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = promptDraft,
                        onValueChange = { promptDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { viewModel.setSystemPrompt(promptDraft) }) {
                        Text("Save system prompt")
                    }
                }
            }

            // ---- Security ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Security", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "• API keys live in AES-256 encrypted storage (Android Keystore).\n" +
                            "• Keys are excluded from cloud backup.\n" +
                            "• All traffic is HTTPS; plain HTTP is allowed only to localhost.\n" +
                            "• Release builds strip all logging and obfuscate the code.\n" +
                            "• ${state.configuredKeyCount} key(s) currently saved.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = { confirmRemoveKeys = true }) {
                        Text("Remove all API keys")
                    }
                }
            }

            Text(
                "Personal Assistant v2.4 · Android 11+ · AI requests are sent to your selected provider.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showVoices) {
        AlertDialog(onDismissRequest = { showVoices = false }, title = { Text("Choose assistant voice") },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    LanguageRow("System default", selectedVoice.isEmpty()) { viewModel.setVoiceName(""); showVoices = false }
                    if (voices.isEmpty()) Text("No voices reported yet. Install or enable a text-to-speech engine in Android settings.")
                    voices.forEach { voice ->
                        LanguageRow("${voice.locale} · ${voice.name}${if (voice.networkRequired) " · network" else ""}", selectedVoice == voice.name) {
                            viewModel.setVoiceName(voice.name); showVoices = false
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { showVoices = false }) { Text("Close") } })
    }

    if (confirmRemoveKeys) {
        AlertDialog(
            onDismissRequest = { confirmRemoveKeys = false },
            title = { Text("Remove all API keys?") },
            text = { Text("Every saved key will be permanently deleted from encrypted storage.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeAllKeys()
                    confirmRemoveKeys = false
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveKeys = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LanguageRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
    ) {
        Icon(
            if (selected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else Color.Gray
        )
        Spacer(Modifier.padding(horizontal = 4.dp))
        Text(label, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null)
        }
    }
}
