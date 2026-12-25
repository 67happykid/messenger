package com.example.messenger.data.local.mapper

import com.example.messenger.data.chat.RemoteMessage
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.local.model.ThreadWithMessages
import com.example.messenger.domain.message.Message
import com.example.messenger.domain.message.MessageStatus
import com.example.messenger.domain.message.MessageThread

internal fun ThreadWithMessages.toDomain() = MessageThread(
    messages = messages.map { it.toDomain() },
    lastSyncMillis = thread.lastSyncMillis,
    hasOlder = thread.beforeCursor != null
)

internal fun MessageEntity.toDomain() = Message(
    id = id,
    text = text,
    isFromMe = isFromMe,
    timestamp = timestamp,
    status = when (status) {
        "pending" -> MessageStatus.PENDING
        "sending" -> MessageStatus.SENDING
        "failed" -> MessageStatus.FAILED
        "synced" -> MessageStatus.SYNCED
        else -> MessageStatus.UNKNOWN
    },
    inHistory = inHistory,
    uncertain = uncertain
)

internal fun RemoteMessage.toEntity(chatId: Int, inHistory: Boolean) = MessageEntity(
    chatId, message.id, sequence, message.text, message.isFromMe, message.timestamp, "synced", inHistory
)
