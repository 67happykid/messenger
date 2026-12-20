package com.example.messenger.data.local.mapper

import com.example.messenger.data.chat.RemoteMessage
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.repository.ChatMessage

internal fun MessageEntity.toDomain() = ChatMessage(id = id, text = text, isFromMe = isFromMe, timestamp = timestamp)

internal fun RemoteMessage.toEntity(chatId: Int, inHistory: Boolean) = MessageEntity(
    chatId, message.id, sequence, message.text, message.isFromMe, message.timestamp, "synced", inHistory
)