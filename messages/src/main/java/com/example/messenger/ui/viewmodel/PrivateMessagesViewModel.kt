package com.example.messenger.ui.viewmodel

import com.example.messenger.domain.message.MessageSession
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.messenger.domain.message.MessageRepository
import com.example.messenger.domain.usecase.message.ObserveMessagesUseCase
import com.example.messenger.domain.usecase.message.RefreshMessagesUseCase
import com.example.messenger.domain.usecase.message.SearchMessagesUseCase
import com.example.messenger.domain.usecase.message.SendMessageUseCase
import com.example.messenger.domain.message.MessageError
import com.example.messenger.ui.state.PrivateMessagesUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = PrivateMessagesViewModel.Factory::class)
class PrivateMessagesViewModel @AssistedInject constructor(
    @Assisted private val chatId: Int,
    private val repository: MessageRepository,
    private val observeMessages: ObserveMessagesUseCase,
    private val refresh: RefreshMessagesUseCase,
    private val search: SearchMessagesUseCase,
    private val send: SendMessageUseCase,
    private val session: MessageSession
) : ViewModel() {
    private val _uiState = MutableStateFlow(PrivateMessagesUiState())
    val uiState = _uiState.asStateFlow()
    private val searchRetry = MutableStateFlow(0)
    @AssistedFactory
    interface Factory {
        fun create(chatId: Int): PrivateMessagesViewModel
    }

    private var visible = false

    fun onVisibilityChanged(isVisible: Boolean) {
        visible = isVisible
        session.setVisible(chatId, isVisible)
    }

    private var runningPage = false
    private var runningSync = false

    init {
        viewModelScope.launch {
            observeMessages(chatId, uiState.map { it.submittedSearchQuery })
                .flowOn(Dispatchers.Default)
                .collect { selection ->
                    _uiState.update { state ->
                        state.copy(
                            messages = selection.history,
                            searchResults = if (state.submittedSearchQuery == selection.query) {
                                selection.matches
                            } else state.searchResults,
                            pendingIds = selection.pendingIds,
                            cancellableIds = selection.cancellableIds,
                            failedIds = selection.failedIds,
                            lastSyncMillis = selection.lastSyncMillis,
                            hasMoreMessages = selection.hasOlder
                        )
                    }
                }
        }
        observeSearch()
        viewModelScope.launch {
            if (refresh.needsRefresh(chatId)) {
                sync()
            } else {
                _uiState.update { it.copy(isLoadingMessages = false) }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(POLL_INTERVAL_MS)
                if (visible && _uiState.value.syncError != MessageError.Unauthorized) {
                    sync()
                }
            }
        }
    }

    fun refreshMessages() = sync(retryPaging = true)

    private fun sync(retryPaging: Boolean = false) {
        if (runningSync || runningPage) return
        if (_uiState.value.syncError == MessageError.Unauthorized) session.reauthorize()
        runningSync = true
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                val result = refresh(chatId)
                _uiState.update { state ->
                    val resetPaging = retryPaging && result == null
                    state.copy(
                        syncError = result,
                        loadFailed = state.loadFailed && !resetPaging,
                        loadError = if (resetPaging) null else state.loadError
                    )
                }
            } finally {
                runningSync = false
                _uiState.update { it.copy(isRefreshing = false, isLoadingMessages = false) }
            }
        }
    }

    fun loadMoreMessages() {
        val state = _uiState.value
        if (runningPage || runningSync || !state.hasMoreMessages) return
        if (state.loadError == MessageError.Unauthorized) session.reauthorize()
        runningPage = true
        _uiState.update { it.copy(isLoadingMessages = true, loadError = null, loadFailed = false) }
        viewModelScope.launch {
            try {
                val error = repository.older(chatId)
                _uiState.update { it.copy(loadError = error, loadFailed = error != null) }
            } finally {
                runningPage = false
                _uiState.update { it.copy(isLoadingMessages = false) }
            }
        }
    }

    fun updateMessageQuery(value: String) {
        _uiState.update { it.copy(messageQuery = value) }
    }

    fun sendMessage(): Boolean {
        if (!send(chatId, _uiState.value.messageQuery)) return false
        _uiState.update { it.copy(messageQuery = "") }
        return true
    }

    fun cancelSend(messageId: String) {
        viewModelScope.launch { repository.cancel(chatId, messageId) }
    }

    fun retrySend(messageId: String) {
        session.reauthorize()
        viewModelScope.launch { repository.retry(chatId, messageId) }
    }

    fun updateSearchQuery(value: String) {
        val query = search.normalize(value)
        _uiState.update {
            if (query == it.submittedSearchQuery) it.copy(searchQuery = value)
            else it.copy(
                searchQuery = value, submittedSearchQuery = query, searchResults = emptyList(), searchError = null
            )
        }
    }

    fun retrySearch() {
        if (_uiState.value.searchError == MessageError.Unauthorized) session.reauthorize()
        searchRetry.update { it + 1 }
    }

    @OptIn(FlowPreview::class)
    private fun observeSearch() {
        val queries = uiState.map { it.submittedSearchQuery }.distinctUntilChanged()
            .debounce { if (it.isBlank()) 0L else 300L }
        viewModelScope.launch {
            combine(queries, searchRetry) { query, revision -> query to revision }
                .collectLatest { (query, _) ->
                    if (query.isBlank() || _uiState.value.submittedSearchQuery != query) return@collectLatest
                    val error = search(chatId, query)
                    _uiState.update { state ->
                        if (state.submittedSearchQuery == query) state.copy(searchError = error) else state
                    }
                }
        }
    }

    companion object {
        const val CACHE_TTL_MS = RefreshMessagesUseCase.CACHE_TTL_MS
        private const val POLL_INTERVAL_MS = 3_000L
    }
}
