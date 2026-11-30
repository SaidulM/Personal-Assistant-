package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.db.ChatSessionEntity
import com.personalassistant.data.db.MemoryFactEntity
import com.personalassistant.data.db.MemoryStateEntity
import com.personalassistant.data.memory.MemoryManager
import com.personalassistant.data.prefs.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class MemoryUiState(
    val sessions: List<ChatSessionEntity> = emptyList(),
    val activeSessionId: Long = 0L,
    val sessionFacts: List<MemoryFactEntity> = emptyList(),
    val sessionSummary: String = "",
    val globalFacts: List<MemoryFactEntity> = emptyList(),
    val globalSummary: String = "",
    val bufferSize: Int = 12,
    val messageCount: Int = 0,
    val summarizedCount: Int = 0,
    val recentMessages: List<com.personalassistant.data.db.MessageEntity> = emptyList()
)

class MemoryViewModel(
    private val db: AppDatabase,
    private val prefs: AppPreferences,
    private val memory: MemoryManager
) : ViewModel() {

    private val _state = MutableStateFlow(MemoryUiState())
    val state: StateFlow<MemoryUiState> = _state

    init {
        viewModelScope.launch {
            combine(
                db.chatSessionDao().all(),
                prefs.activeSessionId,
                prefs.bufferSize
            ) { sessions, activeId, bufferSize ->
                Triple(sessions, activeId, bufferSize)
            }.collectLatest { (sessions, activeId, bufferSize) ->
                val sessionId = if (activeId != 0L) activeId else (sessions.firstOrNull()?.id ?: 0L)
                combine(
                    db.memoryFactDao().forSession(sessionId),
                    db.memoryStateDao().observe(sessionId),
                    db.memoryFactDao().global(),
                    db.memoryStateDao().observe(MemoryManager.GLOBAL_SESSION),
                    db.messageDao().forSession(sessionId)
                ) { sessionFacts, sessionSummary, globalFacts, globalSummary, messages ->
                    MemoryUiState(sessions = sessions, activeSessionId = sessionId,
                        sessionFacts = sessionFacts, sessionSummary = sessionSummary?.summary.orEmpty(),
                        globalFacts = globalFacts, globalSummary = globalSummary?.summary.orEmpty(),
                        bufferSize = bufferSize, messageCount = messages.size,
                        summarizedCount = (sessionSummary?.summarizedCount ?: 0).coerceIn(0, messages.size),
                        recentMessages = messages.takeLast(10))
                }.collect { _state.value = it }
            }
        }
    }

    // ---- Per-chat facts ----

    fun addSessionFact(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val sessionId = _state.value.activeSessionId
            if (sessionId != 0L) {
                db.memoryFactDao().insert(MemoryFactEntity(sessionId = sessionId, text = trimmed))
            }
        }
    }

    // ---- Global facts ----

    fun addGlobalFact(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            db.memoryFactDao().insert(
                MemoryFactEntity(sessionId = MemoryManager.GLOBAL_SESSION, text = trimmed)
            )
        }
    }

    fun updateFact(id: Long, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val all = _state.value.sessionFacts + _state.value.globalFacts
            val existing = all.firstOrNull { it.id == id } ?: return@launch
            db.memoryFactDao().update(existing.copy(text = trimmed))
        }
    }

    fun deleteFact(id: Long) {
        viewModelScope.launch { db.memoryFactDao().delete(id) }
    }

    // ---- Summaries ----

    fun saveSessionSummary(text: String) {
        viewModelScope.launch {
            val sessionId = _state.value.activeSessionId
            if (sessionId == 0L) return@launch
            val current = db.memoryStateDao().get(sessionId)
                ?: MemoryStateEntity(sessionId = sessionId)
            db.memoryStateDao().save(current.copy(summary = text.trim()))
        }
    }

    fun saveGlobalSummary(text: String) {
        viewModelScope.launch {
            val current = db.memoryStateDao().get(MemoryManager.GLOBAL_SESSION)
                ?: MemoryStateEntity(sessionId = MemoryManager.GLOBAL_SESSION)
            db.memoryStateDao().save(current.copy(summary = text.trim()))
        }
    }

    fun setBufferSize(size: Int) {
        viewModelScope.launch { prefs.setBufferSize(size) }
    }

    fun clearSessionMemory() {
        viewModelScope.launch {
            val sessionId = _state.value.activeSessionId
            if (sessionId != 0L) memory.clearSessionMemory(sessionId)
        }
    }

    fun clearGlobalMemory() {
        viewModelScope.launch { memory.clearGlobalMemory() }
    }

    companion object {
        fun factory(
            db: AppDatabase,
            prefs: AppPreferences,
            memory: MemoryManager
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MemoryViewModel(db, prefs, memory) as T
            }
        }
    }
}
