package com.example.messenger.data.local.mapper

import com.example.messenger.data.local.entity.ChatEntity
import com.example.messenger.data.local.entity.UserEntity
import com.example.messenger.data.local.model.ChatQueryWithItems
import com.example.messenger.data.local.model.ChatWithPeer
import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.domain.ChatSummary
import com.example.messenger.domain.UserSummary
import java.util.Locale

fun UserSummary.toEntity(): UserEntity {
    return UserEntity(
        id = id,
        displayName = displayName
    )
}

fun ChatSummary.toEntity(): ChatEntity {
    return ChatEntity(
        id = id,
        title = title,
        lastMessage = lastMessage,
        peerId = peer?.id,
        normalizedTitle = title.lowercase(Locale.ROOT)
    )
}

fun UserEntity.toDomain(): UserSummary {
    return UserSummary(
        id = id,
        displayName = displayName
    )
}

fun ChatWithPeer.toDomain(): ChatSummary {
    return ChatSummary(
        id = chat.id,
        title = chat.title,
        lastMessage = chat.lastMessage,
        peer = peer?.toDomain()
    )
}

fun ChatQueryWithItems.toDomain(): ChatSnapshot {
    return ChatSnapshot(
        items = items
            .sortedBy { it.item.position }
            .map { it.chat.toDomain() },
        nextCursor = query.nextCursor,
        lastRefreshAtMillis = query.lastRefreshAtMillis
    )
}