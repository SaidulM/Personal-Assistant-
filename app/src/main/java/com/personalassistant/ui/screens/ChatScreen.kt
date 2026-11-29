package com.personalassistant.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.data.api.ProviderCatalog
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.ui.theme.AmberPaid
import com.personalassistant.ui.theme.GreenFree
import com.personalassistant.ui.viewmodels.ChatViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onGoToProviders: () -> Unit) {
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

    val context = LocalContext.current

    fun startTranscription() {
        viewModel.transcribe(
            onText = { text -> input = text },
            onError = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
        )
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startTranscription()
        } else {
            scope.launch { snackbar.showSnackbar("Microphone permission is needed for voice input.") }
        }
    }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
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
                    if (state.hasProvider) {
                        IconButton(onClick = { showModelMenu = true }) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Change model")
                        }
                        IconButton(onClick = { viewModel.newChat() }) {
                            Icon(Icons.Default.Add, contentDescription = "New chat")
                        }
                    }
                }
            )
            if (showModelMenu) {
                ModelPickerMenu(
                    onDismiss = { showModelMenu = false },
                    onPick = { providerId, modelId ->
                        viewModel.switchProviderModel(providerId, modelId)
                        showModelMenu = false
                    }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            InputBar(
                value = input,
                onValueChange = { input = it },
                isListening = state.isListening,
                isLoading = state.isLoading,
                isWakeListening = state.isWakeListening,
                wakeWordActive = state.wakeWordActive,
                agentName = state.agentName,
                onMicClick = {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    viewModel.transcribe(
                        onText = { text -> input = text },
                        onError = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                    )
                },
                onSend = {
                    viewModel.send(input)
                    input = ""
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!state.hasProvider) {
                SetupPrompt(onGoToProviders = onGoToProviders)
            } else if (state.messages.isEmpty()) {
                EmptyChat(agentName = state.agentName)
            } else {
                MessageList(messages = state.messages, isLoading = state.isLoading)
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
            "Hi, I'm $agentName.",
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Type a message or tap the mic and speak — I'll transcribe it for you.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MessageList(messages: List<MessageEntity>, isLoading: Boolean) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, isLoading) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(messages, key = { it.id }) { message ->
            MessageBubble(message)
        }
        if (isLoading) {
            item {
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
private fun MessageBubble(message: MessageEntity) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                }
            )
        ) {
            Text(
                text = message.content,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    isListening: Boolean,
    isLoading: Boolean,
    isWakeListening: Boolean,
    wakeWordActive: Boolean,
    agentName: String,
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMicClick) {
                Icon(
                    if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = "Speak to transcribe",
                    tint = if (isListening) Color.Red else MaterialTheme.colorScheme.primary
                )
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(if (isListening) "Listening…" else "Message")
                },
                singleLine = false,
                maxLines = 4
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onSend, enabled = !isLoading && value.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }
}

@Composable
private fun ModelPickerMenu(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val app = remember { PersonalAssistantApp.instance() }
    val configured = remember { app.container.repository.configuredProviders() }
    DropdownMenu(onDismissRequest = onDismiss) {
        configured.forEach { provider ->
            DropdownMenuItem(
                text = { Text(provider.name, style = MaterialTheme.typography.labelLarge) },
                onClick = {},
                enabled = false,
                expanded = false
            )
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto — best (${provider.bestModel().displayName})")
                    }
                },
                trailingIcon = { Icon(Icons.Default.Check, contentDescription = null) },
                onClick = { onPick(provider.id, AppPreferences.AUTO) },
                expanded = false
            )
            provider.models.forEach { model ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(model.displayName)
                            Spacer(Modifier.width(8.dp))
                            PriceBadge(isFree = model.isFree)
                        }
                    },
                    onClick = { onPick(provider.id, model.id) },
                    expanded = false
                )
            }
        }
    }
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
