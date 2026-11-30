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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import com.personalassistant.data.db.MemoryFactEntity
import com.personalassistant.ui.viewmodels.MemoryViewModel

/**
 * Memory tab with two scopes:
 *  - "This chat": facts + summary that belong to the active conversation only.
 *  - "Global": one final memory covering ALL chats (editable).
 * Older messages are chunked and summarized automatically to keep token
 * usage low; everything here is editable text.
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
    var tabIndex by remember { mutableStateOf(0) }
    var newFact by remember { mutableStateOf("") }
    var editingSummary by remember { mutableStateOf(false) }
    var summaryDraft by remember { mutableStateOf("") }
    var editingFactId by remember { mutableStateOf<Long?>(null) }
    var factDraft by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    val isGlobal = tabIndex == 1
    val facts = if (isGlobal) state.globalFacts else state.sessionFacts
    val summary = if (isGlobal) state.globalSummary else state.sessionSummary
    val chatTitle = state.sessions.firstOrNull { it.id == state.activeSessionId }?.title ?: "this chat"

    Scaffold(
        topBar = { TopAppBar(title = { Text("Memory") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = tabIndex) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text("This chat") }
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    text = { Text("Global") }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    if (isGlobal) {
                        "One final memory covering all your chats. The assistant " +
                            "uses this to remember you across conversations."
                    } else {
                        "Memory for \"$chatTitle\" (${state.messageCount} messages). " +
                            "Full messages are saved locally. AI summary: ${state.summarizedCount} of ${state.messageCount} messages processed in batches of six; summaries may omit details."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // ---- Summary ----
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (isGlobal) "Global summary" else "Chat summary",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                summaryDraft = summary
                                editingSummary = true
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit summary")
                            }
                        }
                        Text(
                            summary.ifBlank { "(No summary yet. Your messages are saved in chat history; summary generation needs a working provider and may take time.)" },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                if (!isGlobal && state.recentMessages.isNotEmpty()) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Recently saved messages", style = MaterialTheme.typography.titleSmall)
                            Text("Full archive is in Chat history. Showing the latest 10 messages.", style = MaterialTheme.typography.bodySmall)
                            state.recentMessages.forEach { message ->
                                Text("${if (message.role == "user") "You" else "Assistant"}: ${message.content.take(250)}${if (message.content.length > 250) "…" else ""}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }

                // ---- Facts ----
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            if (isGlobal) "Things to always remember" else "Things to remember in this chat",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(8.dp))
                        facts.forEach { fact ->
                            FactRow(
                                fact = fact,
                                editing = editingFactId == fact.id,
                                draft = factDraft,
                                onDraftChange = { factDraft = it },
                                onEdit = {
                                    editingFactId = fact.id
                                    factDraft = fact.text
                                },
                                onSave = {
                                    viewModel.updateFact(fact.id, factDraft)
                                    editingFactId = null
                                },
                                onDelete = { viewModel.deleteFact(fact.id) }
                            )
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
                                if (isGlobal) viewModel.addGlobalFact(newFact)
                                else viewModel.addSessionFact(newFact)
                                newFact = ""
                            }) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Text("Add")
                            }
                        }
                    }
                }

                // ---- Buffer size (chunk window) ----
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
                            "Recent messages and relevant older excerpts are included alongside the summary. The full archive is saved locally but is not all sent on every request.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(onClick = { confirmClear = true }) {
                    Text(if (isGlobal) "Clear global memory" else "Clear this chat's memory")
                }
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
                    if (isGlobal) viewModel.saveGlobalSummary(summaryDraft)
                    else viewModel.saveSessionSummary(summaryDraft)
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
            title = { Text("Clear memory?") },
            text = {
                Text(
                    if (isGlobal) {
                        "This deletes the global summary and all long-term facts. Future summaries may recreate details from chat summaries that are kept."
                    } else {
                        "This deletes this chat's summary and facts. Chat history is kept and may be summarized again; the global summary may also retain details."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (isGlobal) viewModel.clearGlobalMemory()
                    else viewModel.clearSessionMemory()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FactRow(
    fact: MemoryFactEntity,
    editing: Boolean,
    draft: String,
    onDraftChange: (String) -> Unit,
    onEdit: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (editing) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            TextButton(onClick = onSave) { Text("Save") }
        } else {
            Text(fact.text, modifier = Modifier.weight(1f))
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "Edit")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete")
            }
        }
    }
}
