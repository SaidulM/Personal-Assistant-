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
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Chat history
// ---------------------------------------------------------------------------

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "user" or "assistant" */
    val role: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY id ASC")
    fun all(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY id ASC")
    suspend fun allOnce(): List<MessageEntity>

    @Query("SELECT * FROM messages ORDER BY id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity)

    @Query("DELETE FROM messages")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun count(): Int
}

// ---------------------------------------------------------------------------
// Long-term memory facts (things the assistant should remember about the user)
// ---------------------------------------------------------------------------

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface MemoryFactDao {
    @Query("SELECT * FROM memory_facts ORDER BY createdAt ASC")
    fun all(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts ORDER BY createdAt ASC")
    suspend fun allOnce(): List<MemoryFactEntity>

    @Insert
    suspend fun insert(fact: MemoryFactEntity)

    @Update
    suspend fun update(fact: MemoryFactEntity)

    @Query("DELETE FROM memory_facts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memory_facts")
    suspend fun clear()
}

// ---------------------------------------------------------------------------
// Rolling conversation summary (LangChain ConversationSummaryBufferMemory style)
// ---------------------------------------------------------------------------

@Entity(tableName = "memory_state")
data class MemoryStateEntity(
    @PrimaryKey val id: Int = 1,
    val summary: String = "",
    /** How many messages were already folded into [summary]. */
    val summarizedCount: Int = 0
)

@Dao
interface MemoryStateDao {
    @Query("SELECT * FROM memory_state WHERE id = 1")
    suspend fun get(): MemoryStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: MemoryStateEntity)
}

// ---------------------------------------------------------------------------

@Database(
    entities = [MessageEntity::class, MemoryFactEntity::class, MemoryStateEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun memoryFactDao(): MemoryFactDao
    abstract fun memoryStateDao(): MemoryStateDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "personal_assistant.db"
                ).build().also { INSTANCE = it }
            }
    }
}
