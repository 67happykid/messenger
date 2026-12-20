package com.example.messenger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.messenger.data.local.entity.ChatEntity
import com.example.messenger.data.local.entity.ChatQueryEntity
import com.example.messenger.data.local.entity.ChatQueryItemEntity
import com.example.messenger.data.local.entity.UserEntity
import com.example.messenger.data.local.model.ChatQueryWithItems
import com.example.messenger.data.local.model.ChatWithPeer
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ChatDao {

    @Transaction
    @Query(
        """
        SELECT *
        FROM chat_queries
        WHERE `key` = :queryKey
        """
    )
    abstract fun observeQuery(
        queryKey: String
    ): Flow<ChatQueryWithItems?>

    @Transaction
    @Query(
        """
        SELECT *
        FROM chat_queries
        WHERE `key` = :queryKey
        """
    )
    abstract suspend fun readQuery(
        queryKey: String
    ): ChatQueryWithItems?

    @Transaction
    @Query(
        """
        SELECT *
        FROM chats
        ORDER BY id
        """
    )
    abstract fun observeAllChats(): Flow<List<ChatWithPeer>>

    @Query(
        """
    SELECT MIN(lastRefreshAtMillis)
    FROM chat_queries
    """
    )
    abstract fun observeOldestRefreshTime(): Flow<Long?>

    @Upsert
    protected abstract suspend fun upsertUsers(
        users: List<UserEntity>
    )

    @Upsert
    protected abstract suspend fun upsertChats(
        chats: List<ChatEntity>
    )

    @Upsert
    protected abstract suspend fun upsertQuery(
        query: ChatQueryEntity
    )

    @Query(
        """
        DELETE FROM chat_query_items
        WHERE queryKey = :queryKey
        """
    )
    protected abstract suspend fun deleteQueryItems(
        queryKey: String
    )

    @Insert
    protected abstract suspend fun insertQueryItems(
        items: List<ChatQueryItemEntity>
    )

    @Transaction
    open suspend fun saveQuerySnapshot(
        query: ChatQueryEntity,
        users: List<UserEntity>,
        chats: List<ChatEntity>,
        items: List<ChatQueryItemEntity>
    ) {
        require(items.all { it.queryKey == query.key }) {
            "Все элементы должны относиться к сохраняемому запросу"
        }

        upsertUsers(users)
        upsertChats(chats)
        upsertQuery(query)

        deleteQueryItems(query.key)
        insertQueryItems(items)
    }
}