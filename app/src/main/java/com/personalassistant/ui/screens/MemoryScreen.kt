package com.personalassistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.ui.viewmodels.MemoryViewModel

/**
 * Memory tab — everything here is editable:
 *  - rolling conversation summary,
 *  - long-term facts (add / edit / delete),
 *  - how many recent messages are kept verbatim (buffer size),
 *  - clear all memory.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen() {
    val app = remember { PersonalAssistantApp.instance() }
    val viewModel: MemoryViewModel = viewModel(
        factory = MemoryViewModel.factory(
            app.container.db,
            app.container.prefs,
            app.container.memory
        )
    )
    val state by viewModel.state.collectAsState()
    var newFact by remember { mutableStateOf("") }
    var editingSummary by remember { mutableStateOf(false) }
    var summaryDraft by remember { mutableStateOf("") }
    var editingFactId by remember { mutableStateOf<Long?>(null) }
    var factDraft by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Memory") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "The assistant remembers ${state.messageCount} messages. " +
                    "Recent messages are kept verbatim; older ones are folded into the " +
                    "summary below so nothing important is lost. Edit anything here — " +
                    "changes apply to the next reply.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // ---- Rolling summary ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Conversation summary",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            summaryDraft = state.summary
                            editingSummary = true
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit summary")
                        }
                    }
                    Text(
                        state.summary.ifBlank { "(No summary yet — it builds up automatically as you chat.)" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // ---- Long-term facts ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Things to remember", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    state.facts.forEach { fact ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (editingFactId == fact.id) {
                                OutlinedTextField(
                                    value = factDraft,
                                    onValueChange = { factDraft = it },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                                TextButton(onClick = {
                                    viewModel.updateFact(fact.id, factDraft)
                                    editingFactId = null
                                }) { Text("Save") }
                            } else {
                                Text(fact.text, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    editingFactId = fact.id
                                    factDraft = fact.text
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit")
                                }
                                IconButton(onClick = { viewModel.deleteFact(fact.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newFact,
                            onValueChange = { newFact = it },
                            label = { Text("e.g. My name is Saidul, I like tea") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            viewModel.addFact(newFact)
                            newFact = ""
                        }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Text("Add")
                        }
                    }
                }
            }

            // ---- Buffer size ----
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "Recent messages kept verbatim: ${state.bufferSize}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = state.bufferSize.toFloat(),
                        onValueChange = { viewModel.setBufferSize(it.toInt()) },
                        valueRange = 2f..50f,
                        steps = 47
                    )
                    Text(
                        "Higher = the assistant remembers more of the exact wording, " +
                            "but uses more tokens per reply.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedButton(onClick = { confirmClear = true }) {
                Text("Clear all memory")
            }
        }
    }

    if (editingSummary) {
        AlertDialog(
            onDismissRequest = { editingSummary = false },
            title = { Text("Edit summary") },
            text = {
                OutlinedTextField(
                    value = summaryDraft,
                    onValueChange = { summaryDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveSummary(summaryDraft)
                    editingSummary = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingSummary = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all memory?") },
            text = { Text("This deletes the summary and all remembered facts. Chat history is kept.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearMemory()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}
