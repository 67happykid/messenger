package com.example.messenger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.local.model.ThreadWithMessages
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Transaction
    @Query("SELECT * FROM message_threads WHERE chatId = :chatId")
    fun observe(chatId: Int): Flow<ThreadWithMessages?>

    @Query("SELECT * FROM message_threads WHERE chatId = :chatId")
    suspend fun thread(chatId: Int): MessageThreadEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureThread(thread: MessageThreadEntity)

    @Upsert suspend fun upsertThread(thread: MessageThreadEntity)
    @Upsert suspend fun upsertMessages(messages: List<MessageEntity>)

    @Query("SELECT * FROM messages WHERE status = 'pending' ORDER BY timestamp, id")
    suspend fun pending(): List<MessageEntity>

    @Query("SELECT id FROM messages WHERE chatId = :chatId AND inHistory = 1")
    suspend fun historyIds(chatId: Int): List<String>

    @Query("DELETE FROM messages WHERE chatId = :chatId AND status = 'synced'")
    suspend fun deleteSynced(chatId: Int)

    @Query("UPDATE messages SET status = 'pending', failureReason = NULL WHERE chatId = :chatId AND id = :id AND status = 'failed'")
    suspend fun retry(chatId: Int, id: String)
}