package com.example.messenger.domain.message

data class MessageThread(
    val messages: List<Message>,
    val lastSyncMillis: Long?,
    val hasOlder: Boolean
)