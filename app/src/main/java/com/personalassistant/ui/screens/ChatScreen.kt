package com.personalassistant.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.ui.theme.AmberPaid
import com.personalassistant.ui.theme.GreenFree
import com.personalassistant.ui.viewmodels.ChatViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.personalassistant.data.attachment.AttachmentText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onGoToProviders: () -> Unit,
    onGoToHistory: () -> Unit,
    onGoToLive: () -> Unit
) {
    val app = remember { PersonalAssistantApp.instance() }
    val viewModel: ChatViewModel = viewModel(
        factory = ChatViewModel.factory(
            app.container.repository,
            app.container.prefs,
            app.container.voice,
            app.container.speaker
        )
    )
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var showModelMenu by remember { mutableStateOf(false) }
    var showWebSearch by remember { mutableStateOf(false) }
    var thinking by remember { mutableStateOf(false) }
    var attachment by remember { mutableStateOf<Pair<String, String>?>(null) }
    val context = LocalContext.current

    fun startTranscription() {
        viewModel.transcribe(
            onText = { text -> input = text },
            onError = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
        )
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val selected = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: "attachment.txt"
                    val content = resolver.openInputStream(uri)?.let { AttachmentText.read(it) }
                        ?: throw IllegalArgumentException("Cannot open the selected file.")
                    name.take(120) to content
                }
                attachment = selected
            } catch (e: Exception) {
                snackbar.showSnackbar(e.message ?: "Could not read file.")
            }
        }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setChatVisible(true, true)
            startTranscription()
        } else {
            scope.launch { snackbar.showSnackbar("Microphone permission is needed for voice input.") }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        fun updateVisible() {
            viewModel.setChatVisible(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_STOP) updateVisible()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        updateVisible()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); viewModel.setChatVisible(false) }
    }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }

    if (showWebSearch) {
        WebSearchDialog(onDismiss = { showWebSearch = false })
    }

    if (showModelMenu) {
        ModelPickerMenu(onDismiss = { showModelMenu = false }, onPick = { providerId, modelId ->
            viewModel.switchProviderModel(providerId, modelId)
            showModelMenu = false
        })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(state.agentName, style = MaterialTheme.typography.titleMedium)
                        if (state.hasProvider) {
                            Text(
                                "${state.providerName} · ${state.modelName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onGoToHistory) {
                        Icon(Icons.Default.History, contentDescription = "Chat history")
                    }
                    if (state.hasProvider) {
                        IconButton(onClick = { viewModel.newChat() }) {
                            Icon(Icons.Default.Add, contentDescription = "New chat")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
                    TextButton(onClick = { showModelMenu = true }, enabled = state.hasProvider, modifier = Modifier.weight(1f)) {
                        Text(if (state.hasProvider) "${state.providerName} · ${state.modelName}" else "Select model", maxLines = 1)
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Change model")
                    }
                    FilterChip(selected = thinking, onClick = { thinking = !thinking }, label = { Text("Think") }, leadingIcon = { Icon(Icons.Default.Psychology, null, Modifier.size(18.dp)) })
                    IconButton(onClick = { showWebSearch = true }) { Icon(Icons.Default.Search, "Search in browser") }
                }
                if (attachment != null) {
                    Row(modifier = Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Text file: ${attachment!!.first} · sent to provider", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                        IconButton(onClick = { attachment = null }) { Icon(Icons.Default.Close, "Remove attachment") }
                    }
                }
            InputBar(
                value = input,
                onValueChange = { input = it },
                isListening = state.isListening,
                partialTranscript = state.partialTranscript,
                isLoading = state.isLoading,
                isWakeListening = state.isWakeListening,
                wakeWordActive = state.wakeWordActive,
                agentName = state.agentName,
                hasAttachment = attachment != null,
                canSend = state.hasProvider && state.activeSessionId != 0L,
                onAttach = { filePicker.launch(arrayOf("text/*", "application/json", "application/xml")) },
                onLive = onGoToLive,
                onMicClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (state.isListening) viewModel.stopTranscribing()
                    else if (granted) startTranscription() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                },
                onSend = {
                    val selected = attachment
                    val message = if (selected == null) input else buildString {
                        if (input.isNotBlank()) append(input).append("\n\n")
                        append("[Attached text file: ").append(selected.first).append("]\n")
                        append(selected.second)
                    }
                    viewModel.send(message, thinking)
                    input = ""
                    attachment = null
                }
            )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!state.hasProvider) {
                SetupPrompt(onGoToProviders = onGoToProviders)
            } else if (state.messages.isEmpty() && state.streamingText.isEmpty()) {
                EmptyChat(agentName = state.agentName)
            } else {
                MessageList(
                    messages = state.messages,
                    isLoading = state.isLoading,
                    streamingText = state.streamingText
                )
            }
        }
    }
}

@Composable
private fun SetupPrompt(onGoToProviders: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "Welcome! Add an API key to get started.",
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Your key is stored encrypted on this device and never leaves it except to call the provider.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onGoToProviders) { Text("Add API key") }
    }
}

@Composable
private fun EmptyChat(agentName: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "Hello, I'm $agentName.",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Type a message or tap the mic and speak — I'll transcribe it for you. " +
                "Tap the wave icon for live voice mode.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MessageList(
    messages: List<MessageEntity>,
    isLoading: Boolean,
    streamingText: String
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, streamingText.length) {
        val target = messages.size + if (streamingText.isNotEmpty()) 1 else 0
        if (target > 0) listState.animateScrollToItem(target - 1)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(messages, key = { it.id }) { message ->
            MessageBubble(message.content, message.role == "user")
        }
        if (streamingText.isNotEmpty()) {
            item(key = "streaming") {
                MessageBubble(streamingText, isUser = false)
            }
        }
        if (isLoading && streamingText.isEmpty()) {
            item(key = "loading") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Thinking…", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(content: String, isUser: Boolean) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated = remember(content, linkColor) {
        buildAnnotatedString {
            append(content)
            Regex("https?://[^\\s<>]+", RegexOption.IGNORE_CASE).findAll(content).forEach { match ->
                val url = match.value.trimEnd('.', ',', ')', ']', '!', '?', ';')
                if (url.isNotBlank()) {
                    val start = match.range.first
                    addStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), start, start + url.length)
                    addStringAnnotation("url", url, start, start + url.length)
                }
            }
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Card(modifier = Modifier.padding(vertical = 2.dp).clip(RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = if (isUser) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)) {
            Column {
                ClickableText(text = annotated, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    onClick = { offset ->
                        annotated.getStringAnnotations("url", offset, offset).firstOrNull()?.item?.let { url ->
                            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            catch (_: Exception) { }
                        }
                    })
                IconButton(onClick = { clipboard.setText(AnnotatedString(content)) }, modifier = Modifier.align(Alignment.End).size(36.dp)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy message", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    isListening: Boolean,
    partialTranscript: String,
    isLoading: Boolean,
    isWakeListening: Boolean,
    wakeWordActive: Boolean,
    agentName: String,
    hasAttachment: Boolean,
    canSend: Boolean,
    onAttach: () -> Unit,
    onLive: () -> Unit,
    onMicClick: () -> Unit,
    onSend: () -> Unit
) {
    Column(modifier = Modifier.padding(8.dp)) {
        if (isWakeListening) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (wakeWordActive) Color.Red else Color(0xFF2E7D32)
                        )
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (wakeWordActive) "Listening… speak now" else "Wake word on — say \"$agentName\"",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        if (isListening && partialTranscript.isNotBlank()) {
            Text(
                partialTranscript,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onAttach) { Icon(Icons.Default.AttachFile, "Attach text file") }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(if (isListening) "Listening…" else "Message")
                },
                singleLine = false,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                )
            )
            IconButton(onClick = onMicClick) {
                Icon(if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = "Speak to transcribe",
                    tint = if (isListening) Color.Red else MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onSend, enabled = canSend && !isLoading && (value.isNotBlank() || hasAttachment)) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        } }
        IconButton(onClick = onLive) {
            Icon(Icons.Default.GraphicEq, contentDescription = "Live voice")
        }
        }
    }
}

@Composable
private fun WebSearchDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val openSearch: (String) -> Unit = { base ->
        val url = base + Uri.encode(query.trim())
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Web search") },
        text = {
            Column {
                Text("This opens a browser. Results are not automatically sent to the assistant.")
                OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Search query") })
            }
        },
        confirmButton = {
            Row {
                TextButton(enabled = query.isNotBlank(), onClick = { openSearch("https://search.brave.com/search?q=") }) { Text("Brave") }
                TextButton(enabled = query.isNotBlank(), onClick = { openSearch("https://duckduckgo.com/?q=") }) { Text("DuckDuckGo") }
                TextButton(enabled = query.isNotBlank(), onClick = { openSearch("https://www.google.com/search?q=") }) { Text("Google") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ModelPickerMenu(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val app = remember { PersonalAssistantApp.instance() }
    val configured = remember { app.container.repository.configuredProviders() }
    val results = remember { mutableStateMapOf<String, Result<List<String>>>() }
    var filter by remember { mutableStateOf("") }
    LaunchedEffect(configured) {
        configured.forEach { provider ->
            launch {
                val key = app.container.keyStore.getKeys(provider.id).firstOrNull().orEmpty()
                results[provider.id] = app.container.client.discoverModelIds(provider, if (provider.requiresKey) key else "")
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a model") },
        text = {
            Column {
                OutlinedTextField(value = filter, onValueChange = { filter = it }, label = { Text("Find model") }, singleLine = true)
                Text("Provider lists do not guarantee chat access or pricing.", style = MaterialTheme.typography.bodySmall)
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    configured.forEach { provider ->
                        item(key = "header-${provider.id}") {
                            Text(provider.name, modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { onPick(provider.id, AppPreferences.AUTO) }) {
                                Text("Auto — ${if (provider.bestFreeModel() != null) "known free when available" else "default, may be paid"}")
                            }
                        }
                        val result = results[provider.id]
                        when {
                            result == null -> item(key = "load-${provider.id}") { Text("Loading live models…") }
                            result.isFailure -> item(key = "error-${provider.id}") { Text("Could not fetch models. Open Providers to retry.", color = MaterialTheme.colorScheme.error) }
                            else -> {
                                val live = result.getOrNull().orEmpty().filter { it.contains(filter, ignoreCase = true) }
                                if (live.isEmpty()) item(key = "empty-${provider.id}") { Text("No matching models returned.") }
                                items(live, key = { "${provider.id}-$it" }) { id ->
                                    val known = provider.modelById(id)
                                    Row(modifier = Modifier.fillMaxWidth().clickable { onPick(provider.id, id) }.padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text(known?.displayName ?: id, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                        if (known != null) PriceBadge(known.isFree)
                                        else if (id.endsWith(":free")) PriceBadge(true)
                                        else Text("Price unknown", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun PriceBadge(isFree: Boolean) {
    AssistChip(
        onClick = {},
        enabled = false,
        label = {
            Text(
                if (isFree) "FREE" else "PAID",
                style = MaterialTheme.typography.labelSmall,
                color = if (isFree) GreenFree else AmberPaid
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            disabledLabelColor = if (isFree) GreenFree else AmberPaid
        ),
        modifier = Modifier.height(24.dp)
    )
}
