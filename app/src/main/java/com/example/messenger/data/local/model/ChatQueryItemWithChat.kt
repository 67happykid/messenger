package com.example.messenger.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import com.example.messenger.data.local.entity.ChatEntity
import com.example.messenger.data.local.entity.ChatQueryItemEntity

data class ChatQueryItemWithChat(
    @Embedded
    val item: ChatQueryItemEntity,

    @Relation(
        entity = ChatEntity::class,
        parentColumn = "chatId",
        entityColumn = "id"
    )
    val chat: ChatWithPeer
)