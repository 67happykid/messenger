package com.example.messenger.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import com.example.messenger.data.local.entity.ChatEntity
import com.example.messenger.data.local.entity.UserEntity

data class ChatWithPeer(
    @Embedded
    val chat: ChatEntity,

    @Relation(
        parentColumn = "peerId",
        entityColumn = "id"
    )
    val peer: UserEntity?
)