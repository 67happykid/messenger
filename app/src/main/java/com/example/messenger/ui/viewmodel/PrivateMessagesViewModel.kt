package com.example.messenger.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.data.repository.InMemoryMessageRepository
import com.example.messenger.data.repository.MessageCursor
import com.example.messenger.ui.state.PrivateMessagesUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.collections.buildSet
import kotlin.collections.emptySet
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce

class PrivateMessagesViewModel(
    private val repository: InMemoryMessageRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(PrivateMessagesUiState())
    val uiState = _uiState.asStateFlow()

    private var initialPageLoaded = false
    private var nextCursor: MessageCursor? = null

    init {
        observeSearchInput()
        viewModelScope.launch {
            uiState.map { it.messages to it.submittedSearchQuery }
                .distinctUntilChanged()
                .collectLatest { (messages, query) ->
                    val matches = if (query.isEmpty()) emptySet() else withContext(Dispatchers.Default) {
                        buildSet {
                            for (message in messages) {
                                ensureActive()
                                if (message.text.contains(query, ignoreCase = true)) add(message.id)
                            }
                        }
                    }
                    _uiState.update { state ->
                        if (state.messages === messages && state.submittedSearchQuery == query) {
                            state.copy(matchingMessageIds = matches)
                        } else {
                            state
                        }
                    }
                }
        }
        loadPage(before = null)
    }

    fun loadMoreMessages() {
        if (_uiState.value.isLoadingMessages) return
        if (initialPageLoaded && nextCursor == null) return
        loadPage(nextCursor)
    }

    private fun loadPage(before: MessageCursor?) {
        _uiState.update { it.copy(isLoadingMessages = true, loadFailed = false) }
        viewModelScope.launch {
            try {
                val page = repository.loadMessages(before, limit = 20)
                nextCursor = page.nextCursor
                initialPageLoaded = true
                _uiState.update {
                    it.copy(
                        messages = page.messages + it.messages,
                        hasMoreMessages = nextCursor != null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(loadFailed = true) }
            } finally {
                _uiState.update { it.copy(isLoadingMessages = false) }
            }
        }
    }

    fun updateMessageQuery(value: String) {
        _uiState.update { it.copy(messageQuery = value) }
    }

    fun sendMessage(): Boolean {
        if (!initialPageLoaded) return false
        val text = _uiState.value.messageQuery.trim()
        if (text.isEmpty()) return false

        val message = ChatMessage(text = text)
        repository.sendMessage(message)
        _uiState.update { it.copy(messages = it.messages + message, messageQuery = "") }
        return true
    }

    fun updateSearchQuery(value: String) {
        _uiState.update {
            if (it.searchQuery == value) it else it.copy(
                searchQuery = value,
                submittedSearchQuery = "",
                matchingMessageIds = emptySet()
            )
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeSearchInput() {
        viewModelScope.launch {
            uiState.map { it.searchQuery }
                .distinctUntilChanged()
                .debounce { if (it.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
                .collect { input ->
                    _uiState.update { state ->
                        if (state.searchQuery == input) {
                            state.copy(submittedSearchQuery = input.trim())
                        } else {
                            state
                        }
                    }
                }
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 300L
        fun factory(repository: InMemoryMessageRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass == PrivateMessagesViewModel::class.java)
                    @Suppress("UNCHECKED_CAST")
                    return PrivateMessagesViewModel(repository) as T
                }
            }
    }
}