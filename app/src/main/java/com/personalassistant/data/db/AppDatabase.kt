package com.personalassistant.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Chat sessions (one row per conversation — the "history panel")
// ---------------------------------------------------------------------------

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "New chat",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val providerId: String = "",
    val modelId: String = ""
)

@Dao
interface ChatSessionDao {
    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    fun all(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    suspend fun allOnce(): List<ChatSessionEntity>

    @Query("SELECT * FROM chat_sessions WHERE id = :id")
    suspend fun get(id: Long): ChatSessionEntity?

    @Insert
    suspend fun insert(session: ChatSessionEntity): Long

    @Update
    suspend fun update(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET updatedAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long = System.currentTimeMillis())

    @Query("UPDATE chat_sessions SET title = :title WHERE id = :id")
    suspend fun setTitle(id: Long, title: String)

    @Query("DELETE FROM chat_sessions WHERE id = :id")
    suspend fun delete(id: Long)
}

// ---------------------------------------------------------------------------
// Chat history (messages belong to a session)
// ---------------------------------------------------------------------------

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long = 0,
    /** "user" or "assistant" */
    val role: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY id ASC")
    fun forSession(sessionId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY id ASC")
    suspend fun forSessionOnce(sessionId: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY id DESC LIMIT :limit")
    suspend fun recentForSession(sessionId: Long, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages ORDER BY id ASC")
    suspend fun allOnce(): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE id = :id AND sessionId = :sessionId AND role = 'user')")
    suspend fun containsUserMessage(sessionId: Long, id: Long): Boolean

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: Long)

    @Query("SELECT COUNT(*) FROM messages WHERE sessionId = :sessionId")
    suspend fun countForSession(sessionId: Long): Int
}

// ---------------------------------------------------------------------------
// Long-term memory facts. sessionId = 0 means GLOBAL memory (all chats).
// ---------------------------------------------------------------------------

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long = 0,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface MemoryFactDao {
    @Query("SELECT * FROM memory_facts WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    fun forSession(sessionId: Long): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    suspend fun forSessionOnce(sessionId: Long): List<MemoryFactEntity>

    @Query("SELECT * FROM memory_facts WHERE sessionId = 0 ORDER BY createdAt ASC")
    fun global(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts WHERE sessionId = 0 ORDER BY createdAt ASC")
    suspend fun globalOnce(): List<MemoryFactEntity>

    @Insert
    suspend fun insert(fact: MemoryFactEntity)

    @Update
    suspend fun update(fact: MemoryFactEntity)

    @Query("DELETE FROM memory_facts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memory_facts WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: Long)

    @Query("DELETE FROM memory_facts WHERE sessionId = 0")
    suspend fun clearGlobal()
}

// ---------------------------------------------------------------------------
// Rolling summaries. sessionId = 0 means the GLOBAL summary (all chats).
// ---------------------------------------------------------------------------

@Entity(tableName = "memory_state")
data class MemoryStateEntity(
    @PrimaryKey val sessionId: Long = 0,
    val summary: String = "",
    /** How many messages were already folded into [summary]. */
    val summarizedCount: Int = 0
)

@Dao
interface MemoryStateDao {
    @Query("SELECT * FROM memory_state WHERE sessionId = :sessionId")
    suspend fun get(sessionId: Long): MemoryStateEntity?

    @Query("SELECT * FROM memory_state WHERE sessionId = :sessionId")
    fun observe(sessionId: Long): Flow<MemoryStateEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: MemoryStateEntity)

    @Query("DELETE FROM memory_state WHERE sessionId = :sessionId")
    suspend fun clear(sessionId: Long)
}

// ---------------------------------------------------------------------------

@Database(
    entities = [
        ChatSessionEntity::class,
        MessageEntity::class,
        MemoryFactEntity::class,
        MemoryStateEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatSessionDao(): ChatSessionDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryFactDao(): MemoryFactDao
    abstract fun memoryStateDao(): MemoryStateDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `chat_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `providerId` TEXT NOT NULL, `modelId` TEXT NOT NULL)")
                db.execSQL("INSERT INTO chat_sessions (id, title, createdAt, updatedAt, providerId, modelId) SELECT 1, 'Previous chat', COALESCE(MIN(timestamp), 0), COALESCE(MAX(timestamp), 0), '', '' FROM messages")
                db.execSQL("CREATE TABLE `messages_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                db.execSQL("INSERT INTO messages_new SELECT id, 1, role, content, timestamp FROM messages")
                db.execSQL("DROP TABLE messages")
                db.execSQL("ALTER TABLE messages_new RENAME TO messages")
                db.execSQL("CREATE TABLE `facts_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `text` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("INSERT INTO facts_new SELECT id, 0, text, createdAt FROM memory_facts")
                db.execSQL("DROP TABLE memory_facts")
                db.execSQL("ALTER TABLE facts_new RENAME TO memory_facts")
                db.execSQL("CREATE TABLE `state_new` (`sessionId` INTEGER NOT NULL, `summary` TEXT NOT NULL, `summarizedCount` INTEGER NOT NULL, PRIMARY KEY(`sessionId`))")
                db.execSQL("INSERT INTO state_new SELECT 1, summary, summarizedCount FROM memory_state WHERE id = 1")
                db.execSQL("DROP TABLE memory_state")
                db.execSQL("ALTER TABLE state_new RENAME TO memory_state")
            }
        }
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "personal_assistant.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build().also { INSTANCE = it }
            }
    }
}
