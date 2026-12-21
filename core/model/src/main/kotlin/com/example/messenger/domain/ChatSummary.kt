package com.example.messenger.domain

data class ChatSummary(
    val id: Int,
    val title: String,
    val lastMessage: String,
    val peer: UserSummary? = null
)