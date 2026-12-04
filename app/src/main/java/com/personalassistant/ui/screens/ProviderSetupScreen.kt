package com.personalassistant.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.ui.viewmodels.CheckState
import com.personalassistant.ui.viewmodels.ProviderUiState
import com.personalassistant.ui.viewmodels.ProviderViewModel

/**
 * Provider setup flow (per spec):
 *   1. Type an API key -> "Check" verifies it against the provider.
 *   2. Only after a successful check does "Save" appear.
 *   3. After saving, the model list appears with FREE / PAID badges and an
 *      "Auto — best model" option. Multiple keys per provider are supported.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderSetupScreen() {
    val app = remember { PersonalAssistantApp.instance() }
    val viewModel: ProviderViewModel = viewModel(
        factory = ProviderViewModel.factory(
            app.container.client,
            app.container.keyStore,
            app.container.prefs
        )
    )
    val states by viewModel.states.collectAsState()
    val fallbackOrder by app.container.prefs.fallbackOrder.collectAsState(initial = emptyList())
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Providers & API keys") }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    "Keys are encrypted on this device and sent to the selected provider for authentication. " +
                        "On authentication failure, another saved key may be tried.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            item {
                Text("Fallback order", style = MaterialTheme.typography.titleMedium)
                Text("Enable saved providers as fallbacks. One failed attempt may switch to the next enabled provider. Keys are tried in their displayed order. Requests may incur provider charges.", style = MaterialTheme.typography.bodySmall)
                val configured = states.filter { it.savedKeys.isNotEmpty() }
                val ordered = fallbackOrder.mapNotNull { id -> configured.firstOrNull { it.provider.id == id } } +
                    configured.filter { it.provider.id !in fallbackOrder }
                ordered.forEach { state ->
                    val id = state.provider.id
                    val index = fallbackOrder.indexOf(id)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(state.provider.name, modifier = Modifier.weight(1f))
                        if (index >= 0) {
                            IconButton(enabled = index > 0, onClick = {
                                val list = fallbackOrder.toMutableList(); java.util.Collections.swap(list, index, index - 1)
                                scope.launch { app.container.prefs.setFallbackOrder(list) }
                            }) { Icon(Icons.Default.ArrowUpward, "Move fallback up") }
                            IconButton(enabled = index < fallbackOrder.lastIndex, onClick = {
                                val list = fallbackOrder.toMutableList(); java.util.Collections.swap(list, index, index + 1)
                                scope.launch { app.container.prefs.setFallbackOrder(list) }
                            }) { Icon(Icons.Default.ArrowDownward, "Move fallback down") }
                        }
                        Switch(checked = index >= 0, onCheckedChange = { enabled ->
                            val list = if (enabled) fallbackOrder + id else fallbackOrder.filter { it != id }
                            scope.launch { app.container.prefs.setFallbackOrder(list) }
                        })
                    }
                }
            }
            items(states, key = { it.provider.id }) { state ->
                ProviderCard(
                    state = state,
                    onKeyInput = { viewModel.onKeyInput(state.provider.id, it) },
                    onCheck = { viewModel.checkKey(state.provider.id) },
                    onSave = { viewModel.saveKey(state.provider.id) },
                    onEnableLocal = { viewModel.enableLocalProvider(state.provider.id) },
                    onRemoveKey = { viewModel.removeKey(state.provider.id, it) },
                    onMoveKey = { from, to -> viewModel.moveKey(state.provider.id, from, to) },
                    onSelectModel = { viewModel.selectModel(state.provider.id, it) },
                    onPaidAuto = { viewModel.setPaidAuto(state.provider.id, it) },
                    onSetActive = { viewModel.setActive(state.provider.id) },
                    onRefreshModels = { viewModel.fetchLiveModels(state.provider.id) }
                )
            }
        }
    }
}

@Composable
private fun ProviderCard(
    state: ProviderUiState,
    onKeyInput: (String) -> Unit,
    onCheck: () -> Unit,
    onSave: () -> Unit,
    onEnableLocal: () -> Unit,
    onRemoveKey: (String) -> Unit,
    onMoveKey: (Int, Int) -> Unit,
    onSelectModel: (String) -> Unit,
    onPaidAuto: (Boolean) -> Unit,
    onSetActive: () -> Unit,
    onRefreshModels: () -> Unit
) {
    var expanded by remember { mutableStateOf(state.savedKeys.isNotEmpty()) }
    var showAllModels by remember { mutableStateOf(false) }
    val provider = state.provider
    val configured = state.savedKeys.isNotEmpty()

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(provider.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        provider.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (configured) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Configured",
                        tint = Color(0xFF2E7D32),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (state.isActive) {
                    Text(
                        "ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null
                )
            }

            if (expanded) {
                Spacer(Modifier.height(10.dp))

                // ---- Saved keys (masked) ----
                state.savedKeys.forEachIndexed { index, key ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            "Key ${index + 1}: ••••••••",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(enabled = index > 0, onClick = { onMoveKey(index, index - 1) }) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move key up")
                        }
                        IconButton(enabled = index < state.savedKeys.lastIndex, onClick = { onMoveKey(index, index + 1) }) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move key down")
                        }
                        IconButton(onClick = { onRemoveKey(key) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove key")
                        }
                    }
                }

                // ---- Add a new key: input -> Check -> Save ----
                if (provider.requiresKey) {
                    Text("Checking may make a small API request and may consume quota or incur charges.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = state.keyInput,
                        onValueChange = onKeyInput,
                        label = { Text("API key") },
                        placeholder = { Text(provider.keyHint) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = onCheck,
                            enabled = state.keyInput.isNotBlank() &&
                                state.checkState != CheckState.Checking
                        ) {
                            Text("Check")
                        }
                        if (state.checkState == CheckState.Checking) {
                            Spacer(Modifier.width(10.dp))
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Checking…", style = MaterialTheme.typography.bodySmall)
                        }
                        if (state.checkState == CheckState.Valid) {
                            Spacer(Modifier.width(10.dp))
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF2E7D32)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Key is valid", color = Color(0xFF2E7D32))
                            Spacer(Modifier.width(10.dp))
                            Button(onClick = onSave) { Text("Save") }
                        }
                        if (state.checkState == CheckState.Invalid) {
                            Spacer(Modifier.width(10.dp))
                            Icon(
                                Icons.Default.Error,
                                contentDescription = null,
                                tint = Color.Red
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Key check failed. Check the key, network and provider access.", color = Color.Red)
                        }
                    }
                } else {
                    // Local provider (Ollama): no key needed.
                    if (!configured) {
                        OutlinedButton(onClick = onEnableLocal) {
                            Text("Enable local server")
                        }
                        if (state.checkState == CheckState.Invalid) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Could not reach the local server. Is Ollama running?",
                                color = Color.Red,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // ---- Model selection (visible once configured) ----
                if (configured) {
                    Spacer(Modifier.height(12.dp))
                    Text("Model", style = MaterialTheme.typography.titleSmall)
                    Text("Auto chooses from known models in the provider list. Subscription or API billing cannot be detected reliably; prices and access may change.", style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Allow paid model for Auto (may incur API charges)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = state.paidAutoEnabled, onCheckedChange = onPaidAuto)
                    }
                    OutlinedButton(onClick = onRefreshModels, enabled = !state.isFetchingModels) { Text("Refresh available models") }
                    ModelRow(
                        label = "Auto — ${if (state.paidAutoEnabled) "best known available (paid allowed)" else "known free only"}",
                        selected = state.selectedModelId == AppPreferences.AUTO,
                        onClick = { onSelectModel(AppPreferences.AUTO) }
                    )
                    if (state.modelError != null) Text(state.modelError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    if (!state.hasFetchedModels && !state.isFetchingModels && state.modelError == null) {
                        Text("Refresh to see models returned by the provider.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.hasFetchedModels && state.liveModelIds.isEmpty()) {
                        Text("The provider returned no models for this account.", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Recommended known chat models", style = MaterialTheme.typography.labelLarge)
                    val recommended = com.personalassistant.data.api.AutoModelResolver.recommended(provider, state.liveModelIds)
                    val visibleIds = if (showAllModels) recommended + state.liveModelIds.filter { it !in recommended } else recommended
                    if (state.hasFetchedModels && recommended.isEmpty()) Text("No known recommended model in this list; use Show all to choose manually.", style = MaterialTheme.typography.bodySmall)
                    if (state.hasFetchedModels && state.liveModelIds.size > recommended.size) {
                        TextButton(onClick = { showAllModels = !showAllModels }) { Text(if (showAllModels) "Show recommended only" else "Show all returned IDs (${state.liveModelIds.size})") }
                    }
                    visibleIds.map { id -> provider.modelById(id) ?: com.personalassistant.data.api.ModelInfo(id, id, false) }.forEach { model ->
                        ModelRow(
                            label = model.displayName,
                            isFree = if (provider.models.any { it.id == model.id }) model.isFree else if (model.id.endsWith(":free", true)) true else null,
                            contextWindow = model.contextWindow,
                            selected = state.selectedModelId == model.id,
                            onClick = { onSelectModel(model.id) }
                        )
                    }
                    if (state.isFetchingModels) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Fetching live model list…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (!state.isActive) {
                        OutlinedButton(onClick = onSetActive) {
                            Text("Use this provider")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    isFree: Boolean? = null,
    contextWindow: String = ""
) {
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
        Spacer(Modifier.width(8.dp))
        Text(label, modifier = Modifier.weight(1f))
        if (isFree != null) {
            PriceBadge(isFree = isFree)
            Spacer(Modifier.width(6.dp))
        }
        if (contextWindow.isNotBlank()) {
            Text(
                contextWindow,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}
