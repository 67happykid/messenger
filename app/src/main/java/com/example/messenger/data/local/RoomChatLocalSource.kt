package com.example.messenger.data.local

import com.example.messenger.data.chat.ChatLocalSource
import com.example.messenger.data.local.dao.ChatDao
import com.example.messenger.data.local.entity.ChatQueryEntity
import com.example.messenger.data.local.entity.ChatQueryItemEntity
import com.example.messenger.data.local.mapper.toDomain
import com.example.messenger.data.local.mapper.toEntity
import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.ChatSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

class RoomChatLocalSource(
    private val chatDao: ChatDao
) : ChatLocalSource {

    override fun observe(
        params: ChatSearchParams
    ): Flow<ChatSnapshot?> {
        val queryKey = params.toCacheKey()

        val normalizedQuery = params.query
            .trim()
            .lowercase(Locale.ROOT)

        val favoriteIds = params.favoriteIds?.toSet()

        return combine(
            chatDao.observeQuery(queryKey),
            chatDao.observeAllChats(),
            chatDao.observeOldestRefreshTime()
        ) { savedQuery, cachedChats, oldestRefreshTime ->

            if (savedQuery != null) {
                return@combine savedQuery.toDomain()
            }

            if (cachedChats.isEmpty() || oldestRefreshTime == null) {
                return@combine null
            }

            val foundChats = cachedChats
                .filter { savedChat ->
                    val chat = savedChat.chat

                    val matchesQuery = chat.normalizedTitle.contains(
                        normalizedQuery
                    )

                    val matchesFavorites =
                        favoriteIds == null ||
                                chat.id in favoriteIds

                    matchesQuery && matchesFavorites
                }
                .map { savedChat ->
                    savedChat.toDomain()
                }

            ChatSnapshot(
                items = foundChats,
                nextCursor = null,
                lastRefreshAtMillis = oldestRefreshTime,
                isLocalSearch = true
            )
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
    }

    override suspend fun read(
        params: ChatSearchParams
    ): ChatSnapshot? {
        val queryKey = params.toCacheKey()

        return chatDao.readQuery(queryKey)
            ?.toDomain()
    }

    override suspend fun save(
        params: ChatSearchParams,
        snapshot: ChatSnapshot
    ) {
        val queryKey = params.toCacheKey()

        val users = snapshot.items
            .mapNotNull { chat ->
                chat.peer
            }
            .associateBy { user ->
                user.id
            }
            .values
            .map { user ->
                user.toEntity()
            }

        val chats = snapshot.items.map { chat ->
            chat.toEntity()
        }

        val query = ChatQueryEntity(
            key = queryKey,
            nextCursor = snapshot.nextCursor,
            lastRefreshAtMillis = snapshot.lastRefreshAtMillis
        )

        val items = snapshot.items.mapIndexed { index, chat ->
            ChatQueryItemEntity(
                queryKey = queryKey,
                chatId = chat.id,
                position = index
            )
        }

        chatDao.saveQuerySnapshot(
            query = query,
            users = users,
            chats = chats,
            items = items
        )
    }
}