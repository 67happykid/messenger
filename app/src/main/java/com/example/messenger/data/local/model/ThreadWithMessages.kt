package com.example.messenger.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.local.entity.MessageThreadEntity

data class ThreadWithMessages(
    @Embedded val thread: MessageThreadEntity,
    @Relation(parentColumn = "chatId", entityColumn = "chatId")
    val messages: List<MessageEntity>
)
