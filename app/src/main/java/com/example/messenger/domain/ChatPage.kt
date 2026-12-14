package com.example.messenger.domain

data class ChatPage(
    val items: List<ChatSummary>,
    val nextCursor: String?
)