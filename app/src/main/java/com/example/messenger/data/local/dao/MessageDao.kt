package com.example.messenger.data.local.dao

import androidx.room.Dao
import com.example.messenger.data.local.entity.MessageNotice
import com.example.messenger.data.local.entity.NoticeLine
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

    @Query("SELECT DISTINCT chatId FROM messages WHERE status IN ('pending', 'sending')")
    suspend fun pendingChats(): List<Int>

    @Query("""SELECT * FROM messages WHERE chatId = :chatId AND status IN ('pending', 'sending')
              ORDER BY timestamp, rowid LIMIT 1""")
    suspend fun head(chatId: Int): MessageEntity?

    @Query("""SELECT MAX(timestamp) FROM messages
              WHERE chatId = :chatId AND status IN ('pending', 'sending')""")
    suspend fun lastQueuedTime(chatId: Int): Long?

    @Query("SELECT id FROM messages WHERE chatId = :chatId AND inHistory = 1")
    suspend fun historyIds(chatId: Int): List<String>

    @Query("DELETE FROM messages WHERE chatId = :chatId AND status = 'synced'")
    suspend fun deleteSynced(chatId: Int)

    @Query("SELECT * FROM messages WHERE chatId = :chatId AND id = :id")
    suspend fun message(chatId: Int, id: String): MessageEntity?

    @Query("""UPDATE messages SET status = 'pending', failureReason = NULL, attemptCount = 0,
              retryAfter = 0, timestamp = :timestamp WHERE chatId = :chatId AND id = :id AND status = 'failed'""")
    suspend fun retry(chatId: Int, id: String, timestamp: Long): Int

    @Query("""DELETE FROM messages WHERE chatId = :chatId AND id = :id
              AND status IN ('pending', 'failed') AND uncertain = 0 AND isFromMe = 1""")
    suspend fun cancel(chatId: Int, id: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addNotices(items: List<MessageNotice>)

    @Query("SELECT DISTINCT chatId FROM message_notices WHERE posted = 0")
    suspend fun changedChats(): List<Int>

    @Query("""SELECT n.id, n.title, m.text, m.sequence, n.posted
              FROM message_notices n JOIN messages m ON m.chatId = n.chatId AND m.id = n.id
              WHERE n.chatId = :chatId ORDER BY m.sequence""")
    suspend fun notices(chatId: Int): List<NoticeLine>

    @Query("UPDATE message_notices SET posted = 1 WHERE chatId = :chatId AND id IN (:ids)")
    suspend fun posted(chatId: Int, ids: List<String>)

    @Query("""DELETE FROM message_notices WHERE chatId = :chatId AND id IN (
              SELECT id FROM messages WHERE chatId = :chatId AND sequence <=
              (SELECT sequence FROM messages WHERE chatId = :chatId AND id = :id))""")
    suspend fun clearThrough(chatId: Int, id: String)

    @Query("DELETE FROM message_notices WHERE chatId = :chatId")
    suspend fun clearNotices(chatId: Int)
}
