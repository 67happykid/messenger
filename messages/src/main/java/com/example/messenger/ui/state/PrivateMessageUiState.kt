package com.example.messenger.ui.state

import com.example.messenger.domain.message.Message
import com.example.messenger.domain.message.MessageError

data class PrivateMessagesUiState(
    val messages: List<Message> = emptyList(),
    val searchResults: List<Message> = emptyList(),
    val messageQuery: String = "",
    val searchQuery: String = "",
    val submittedSearchQuery: String = "",
    val hasMoreMessages: Boolean = false,
    val isLoadingMessages: Boolean = true,
    val loadFailed: Boolean = false,
    val loadError: MessageError? = null,
    val searchError: MessageError? = null,
    val isRefreshing: Boolean = false,
    val lastSyncMillis: Long? = null,
    val syncError: MessageError? = null,
    val pendingIds: Set<String> = emptySet(),
    val cancellableIds: Set<String> = emptySet(),
    val failedIds: Set<String> = emptySet()
)
