package com.personalassistant

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.db.ChatSessionEntity
import com.personalassistant.data.db.ChatStore
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.db.invalidateMemoryState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatStoreAndroidTest {
    @Test fun clearingOrDeletingCannotResurrectAnInflightReply() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        try {
            val store = ChatStore(db)
            val id = db.chatSessionDao().insert(ChatSessionEntity())
            val userId = store.appendIfSessionExists(MessageEntity(sessionId = id, role = "user", content = "hello"))!!
            store.clearChat(id)
            assertNull(store.appendIfSessionExists(MessageEntity(sessionId = id, role = "assistant", content = "late"), userId))
            assertTrue(db.messageDao().forSessionOnce(id).isEmpty())
            val next = store.appendIfSessionExists(MessageEntity(sessionId = id, role = "user", content = "again"))!!
            store.deleteSession(id)
            assertNull(store.appendIfSessionExists(MessageEntity(sessionId = id, role = "assistant", content = "late"), next))
            assertTrue(db.messageDao().forSessionOnce(id).isEmpty())
        } finally { db.close() }
    }

    @Test fun repeatedMemoryClearChangesTheState() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        try {
            invalidateMemoryState(db, 0)
            val first = db.memoryStateDao().get(0)
            invalidateMemoryState(db, 0)
            assertNotEquals(first, db.memoryStateDao().get(0))
            assertEquals("", db.memoryStateDao().get(0)?.summary)
        } finally { db.close() }
    }
}
