package com.example.aura.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

enum class ModelSlot {
    ACTION,
    SPEECH,
    CHAT
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    GATED_AUTH_REQUIRED
}

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isPinned: Boolean = false,
    val systemPrompt: String = "You are Aura, a helpful, concise on-device AI assistant.",
    val activeModelId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String, // "USER", "ASSISTANT", "TOOL"
    val content: String,
    val thinkingContent: String? = null,
    val toolName: String? = null,
    val toolArgsJson: String? = null,
    val toolResultSummary: String? = null,
    val confidence: Float? = null,
    val canUndo: Boolean = false,
    val latencyMetricsJson: String? = null,
    val tokensPerSecond: Float? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "installed_models")
data class InstalledModelEntity(
    @PrimaryKey val id: String, // e.g. "Cactus-Compute/needle3:needle3.cact"
    val repoId: String,
    val fileName: String,
    val slot: String, // ModelSlot.name
    val filePath: String,
    val sizeBytes: Long,
    val sha256: String = "",
    val architecture: String = "",
    val quantization: String = "",
    val contextLength: Int = 4096,
    val chatTemplate: String = "",
    val isDefault: Boolean = false,
    val installedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String, // repoId + ":" + fileName
    val repoId: String,
    val fileName: String,
    val slot: String,
    val quantization: String = "",
    val downloadUrl: String,
    val destinationPath: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val expectedSha256: String = "",
    val status: String = DownloadStatus.QUEUED.name,
    val errorMessage: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY isPinned DESC, updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query(
        """
        SELECT DISTINCT c.* FROM conversations c
        LEFT JOIN messages m ON c.id = m.conversationId
        WHERE c.title LIKE '%' || :query || '%' OR m.content LIKE '%' || :query || '%'
        ORDER BY c.isPinned DESC, c.updatedAt DESC
        """
    )
    fun searchConversations(query: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    suspend fun getMessagesSnapshot(conversationId: Long): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity): Long

    @Update
    suspend fun updateConversation(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun renameConversation(id: Long, title: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE conversations SET isPinned = :pinned, updatedAt = :now WHERE id = :id")
    suspend fun setConversationPinned(id: Long, pinned: Boolean, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity): Long

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: Long)

    @Query("DELETE FROM conversations")
    suspend fun deleteAllConversations()
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM installed_models ORDER BY installedAt DESC")
    fun observeInstalledModels(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_models")
    suspend fun getInstalledModelsSnapshot(): List<InstalledModelEntity>

    @Query("SELECT * FROM installed_models WHERE slot = :slot AND isDefault = 1 LIMIT 1")
    suspend fun getDefaultModelForSlot(slot: String): InstalledModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInstalledModel(model: InstalledModelEntity)

    @Query("UPDATE installed_models SET isDefault = CASE WHEN id = :modelId THEN 1 ELSE 0 END WHERE slot = :slot")
    suspend fun setDefaultModelForSlot(slot: String, modelId: String)

    @Query("DELETE FROM installed_models WHERE id = :modelId")
    suspend fun deleteInstalledModel(modelId: String)

    @Query("SELECT * FROM download_tasks ORDER BY updatedAt DESC")
    fun observeDownloadTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getDownloadTask(id: String): DownloadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadTask(task: DownloadTaskEntity)

    @Query(
        """
        UPDATE download_tasks
        SET downloadedBytes = :downloadedBytes,
            speedBytesPerSec = :speedBytesPerSec,
            etaSeconds = :etaSeconds,
            status = :status,
            updatedAt = :now
        WHERE id = :taskId
        """
    )
    suspend fun updateDownloadProgress(
        taskId: String,
        downloadedBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Long,
        status: String,
        now: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteDownloadTask(id: String)

    @Query("DELETE FROM installed_models")
    suspend fun deleteAllInstalledModels()

    @Query("DELETE FROM download_tasks")
    suspend fun deleteAllDownloadTasks()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY createdAt DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    @Query("DELETE FROM notes")
    suspend fun deleteAllNotes()
}

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        InstalledModelEntity::class,
        DownloadTaskEntity::class,
        NoteEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AuraDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun modelDao(): ModelDao
    abstract fun noteDao(): NoteDao

    companion object {
        @Volatile
        private var INSTANCE: AuraDatabase? = null

        fun getInstance(context: Context): AuraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuraDatabase::class.java,
                    "aura_assistant.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
        }
    }
}
