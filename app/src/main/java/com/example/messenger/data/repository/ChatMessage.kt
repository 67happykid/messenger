package com.example.messenger.data.repository

import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isFromMe: Boolean = true,
    val timestamp: Long = System.currentTimeMillis()
)
