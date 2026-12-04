package com.personalassistant

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.db.ChatSessionEntity
import com.personalassistant.data.db.ChatStore
import com.personalassistant.data.db.MessageEntity
import com.personalassistant.data.db.invalidateMemoryState
import com.personalassistant.data.db.MemoryStateEntity
import com.personalassistant.data.memory.MemoryManager
import com.personalassistant.data.prefs.AppPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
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

    @Test fun clearingChatWhileSummaryRunsDoesNotRestoreOldMemory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val id = db.chatSessionDao().insert(ChatSessionEntity())
            repeat(80) { db.messageDao().insert(MessageEntity(sessionId = id, role = "user", content = "old $it")) }
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val memory = MemoryManager(db, AppPreferences(context))
            val job = async {
                memory.maybeSummarizeSession(id) {
                    started.complete(Unit)
                    resume.await()
                    "old private details"
                }
            }
            started.await()
            ChatStore(db).clearChat(id)
            resume.complete(Unit)
            job.await()
            assertEquals("", db.memoryStateDao().get(id)?.summary)
        } finally { db.close() }
    }

    @Test fun clearingGlobalMemoryWhileSummaryRunsDoesNotRestoreIt() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val id = db.chatSessionDao().insert(ChatSessionEntity())
            db.memoryStateDao().save(MemoryStateEntity(sessionId = id, summary = "old details"))
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val memory = MemoryManager(db, AppPreferences(context))
            val job = async { memory.refreshGlobalSummary { started.complete(Unit); resume.await(); "old details" } }
            started.await()
            memory.clearGlobalMemory()
            resume.complete(Unit)
            job.await()
            assertEquals("", db.memoryStateDao().get(0)?.summary)
        } finally { db.close() }
    }

    @Test fun batchSummaryWaitsForSixMessagesAndRecentMessagesStayInContext() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val id = db.chatSessionDao().insert(ChatSessionEntity())
            db.messageDao().insert(MessageEntity(sessionId = id, role = "user", content = "My name is Rina"))
            db.messageDao().insert(MessageEntity(sessionId = id, role = "assistant", content = "Hello Rina"))
            val memory = MemoryManager(db, AppPreferences(context))
            var calls = 0
            memory.maybeSummarizeSession(id) { calls++; "Name: Rina" }
            assertEquals(0, calls)
            repeat(4) { db.messageDao().insert(MessageEntity(sessionId = id, role = "user", content = "extra $it")) }
            memory.maybeSummarizeSession(id) { calls++; "Name: Rina" }
            assertEquals(1, calls)
            assertEquals("Name: Rina", db.memoryStateDao().get(id)?.summary)
            assertEquals(6, db.memoryStateDao().get(id)?.summarizedCount)
            assertTrue(memory.buildMessages(id).first().content.contains("Never claim to have performed"))
            assertTrue(memory.buildMessages(id).any { it.content == "My name is Rina" })
            assertTrue(memory.buildMessages(id).any { it.content == "Hello Rina" })
        } finally { db.close() }
    }

    @Test fun longBacklogUsesOneSummaryCallPerBatch() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val id = db.chatSessionDao().insert(ChatSessionEntity())
            repeat(50) { db.messageDao().insert(MessageEntity(sessionId = id, role = "user", content = "message $it")) }
            val memory = MemoryManager(db, AppPreferences(context))
            var calls = 0
            memory.maybeSummarizeSession(id) { calls++; "Summary" }
            assertEquals(1, calls)
            assertEquals(6, db.memoryStateDao().get(id)?.summarizedCount)
            assertEquals(50, db.messageDao().countForSession(id))
            assertTrue(memory.buildMessages(id).size <= 14)
            assertEquals("message 49", memory.buildMessages(id).last().content)
        } finally { db.close() }
    }
}
