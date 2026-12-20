package com.example.messenger.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import com.example.messenger.data.local.entity.ChatQueryEntity
import com.example.messenger.data.local.entity.ChatQueryItemEntity

data class ChatQueryWithItems(
    @Embedded
    val query: ChatQueryEntity,

    @Relation(
        entity = ChatQueryItemEntity::class,
        parentColumn = "key",
        entityColumn = "queryKey"
    )
    val items: List<ChatQueryItemWithChat>
)