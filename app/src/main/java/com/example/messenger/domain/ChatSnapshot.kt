package com.example.messenger.domain

data class ChatSnapshot(
    val items: List<ChatSummary>,
    val nextCursor: String?,
    val lastRefreshAtMillis: Long,
    val isLocalSearch: Boolean = false
)