package com.example.messenger.ui.state

import com.example.messenger.data.repository.ChatMessage

data class PrivateMessagesUiState(
    val messages: List<ChatMessage> = emptyList(),
    val searchResults: List<ChatMessage> = emptyList(),
    val messageQuery: String = "",
    val searchQuery: String = "",
    val submittedSearchQuery: String = "",
    val hasMoreMessages: Boolean = false,
    val isLoadingMessages: Boolean = true,
    val loadFailed: Boolean = false
)