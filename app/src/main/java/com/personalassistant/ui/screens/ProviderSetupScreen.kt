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
import androidx.compose.material3.Text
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
                    "Keys are stored encrypted on this device (AES-256) and are never " +
                        "shared or logged. You can save several keys per provider — if one " +
                        "fails, the app automatically tries the next.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            items(states, key = { it.provider.id }) { state ->
                ProviderCard(
                    state = state,
                    onKeyInput = { viewModel.onKeyInput(state.provider.id, it) },
                    onCheck = { viewModel.checkKey(state.provider.id) },
                    onSave = { viewModel.saveKey(state.provider.id) },
                    onEnableLocal = { viewModel.enableLocalProvider(state.provider.id) },
                    onRemoveKey = { viewModel.removeKey(state.provider.id, it) },
                    onSelectModel = { viewModel.selectModel(state.provider.id, it) },
                    onSetActive = { viewModel.setActive(state.provider.id) }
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
    onSelectModel: (String) -> Unit,
    onSetActive: () -> Unit
) {
    var expanded by remember { mutableStateOf(state.savedKeys.isNotEmpty()) }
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
                state.savedKeys.forEach { key ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            "Key: ••••••••${key.takeLast(4)}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemoveKey(key) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove key")
                        }
                    }
                }

                // ---- Add a new key: input -> Check -> Save ----
                if (provider.requiresKey) {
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
                    ModelRow(
                        label = "Auto — ${if (provider.bestFreeModel() != null) "free" else "default, may be paid"} (${provider.defaultModel().displayName})",
                        selected = state.selectedModelId == AppPreferences.AUTO,
                        onClick = { onSelectModel(AppPreferences.AUTO) }
                    )
                    state.displayModels().forEach { model ->
                        ModelRow(
                            label = model.displayName,
                            isFree = if (provider.models.any { it.id == model.id }) model.isFree else null,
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
