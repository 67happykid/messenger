package com.example.messenger.domain.message

import java.util.UUID

enum class MessageStatus { PENDING, SENDING, SYNCED, FAILED, UNKNOWN }

data class Message(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isFromMe: Boolean = true,
    val timestamp: Long = System.currentTimeMillis(),
    val status: MessageStatus = MessageStatus.SYNCED,
    val inHistory: Boolean = true,
    val uncertain: Boolean = false
) {
    val isPending: Boolean
        get() = isFromMe && (status == MessageStatus.PENDING || status == MessageStatus.SENDING)

    val canCancel: Boolean
        get() = isFromMe && !uncertain &&
                (status == MessageStatus.PENDING || status == MessageStatus.FAILED)
}