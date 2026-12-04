package com.personalassistant.data.db

import androidx.room.withTransaction

/** Serialize session deletion and message writes so deleted chats cannot be resurrected. */
class ChatStore(private val db: AppDatabase) {
    suspend fun appendIfSessionExists(message: MessageEntity, requiredUserMessageId: Long? = null): Long? = db.withTransaction {
        if (message.sessionId == 0L || db.chatSessionDao().get(message.sessionId) == null) return@withTransaction null
        if (requiredUserMessageId != null && !db.messageDao().containsUserMessage(message.sessionId, requiredUserMessageId)) return@withTransaction null
        val id = db.messageDao().insert(message)
        db.chatSessionDao().touch(message.sessionId)
        id
    }

    suspend fun deleteSession(sessionId: Long) = db.withTransaction {
        db.messageDao().clearSession(sessionId)
        db.memoryFactDao().clearSession(sessionId)
        db.memoryStateDao().clear(sessionId)
        db.chatSessionDao().delete(sessionId)
    }

    suspend fun clearChat(sessionId: Long) = db.withTransaction {
        db.messageDao().clearSession(sessionId)
        invalidateMemoryState(db, sessionId)
    }
}

/** A changing empty state prevents an in-flight summarizer from undoing a clear. */
suspend fun invalidateMemoryState(db: AppDatabase, sessionId: Long) {
    val old = db.memoryStateDao().get(sessionId)?.summarizedCount ?: 0
    val marker = if (old < 0 && old > Int.MIN_VALUE) old - 1 else -1
    db.memoryStateDao().save(MemoryStateEntity(sessionId = sessionId, summarizedCount = marker))
}
