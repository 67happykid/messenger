package com.example.messenger.ui.state

import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.domain.NetworkError

data class PrivateMessagesUiState(
    val messages: List<ChatMessage> = emptyList(),
    val searchResults: List<ChatMessage> = emptyList(),
    val messageQuery: String = "",
    val searchQuery: String = "",
    val submittedSearchQuery: String = "",
    val hasMoreMessages: Boolean = false,
    val isLoadingMessages: Boolean = true,
    val loadFailed: Boolean = false,
    val loadError: NetworkError? = null,
    val searchError: NetworkError? = null,
    val isRefreshing: Boolean = false,
    val lastSyncMillis: Long? = null,
    val syncError: NetworkError? = null,
    val pendingIds: Set<String> = emptySet(),
    val cancellableIds: Set<String> = emptySet(),
    val failedIds: Set<String> = emptySet()
)