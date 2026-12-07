package com.example.messenger.ui.state

import com.example.messenger.domain.ChatSummary

enum class MainContentState {
    LOADING,
    CONTENT,
    EMPTY,
    EMPTY_SEARCH,
    ERROR
}

data class MainUiState(
    val searchQuery: String = "",
    val onlyFavorites: Boolean = false,
    val visibleChats: List<ChatSummary> = emptyList(),
    val contentState: MainContentState = MainContentState.LOADING,
    val errorMessage: String? = null
)