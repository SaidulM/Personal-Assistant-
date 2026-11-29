package com.personalassistant.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.db.MemoryFactEntity
import com.personalassistant.data.db.MemoryStateEntity
import com.personalassistant.data.memory.MemoryManager
import com.personalassistant.data.prefs.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MemoryUiState(
    val facts: List<MemoryFactEntity> = emptyList(),
    val summary: String = "",
    val bufferSize: Int = 10,
    val messageCount: Int = 0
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
                db.memoryFactDao().all(),
                prefs.bufferSize
            ) { facts, bufferSize -> Pair(facts, bufferSize) }.collect { (facts, bufferSize) ->
                val summary = db.memoryStateDao().get()?.summary ?: ""
                val count = db.messageDao().count()
                _state.value = _state.value.copy(
                    facts = facts,
                    summary = summary,
                    bufferSize = bufferSize,
                    messageCount = count
                )
            }
        }
    }

    fun addFact(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            db.memoryFactDao().insert(MemoryFactEntity(text = trimmed))
        }
    }

    fun updateFact(id: Long, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val existing = _state.value.facts.firstOrNull { it.id == id } ?: return@launch
            db.memoryFactDao().update(existing.copy(text = trimmed))
        }
    }

    fun deleteFact(id: Long) {
        viewModelScope.launch {
            db.memoryFactDao().delete(id)
        }
    }

    fun saveSummary(text: String) {
        viewModelScope.launch {
            val current = db.memoryStateDao().get() ?: MemoryStateEntity()
            db.memoryStateDao().save(current.copy(summary = text.trim()))
        }
    }

    fun setBufferSize(size: Int) {
        viewModelScope.launch {
            prefs.setBufferSize(size)
        }
    }

    fun clearMemory() {
        viewModelScope.launch {
            memory.clearAllMemory()
        }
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
