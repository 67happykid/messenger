package com.example.messenger.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.messenger.data.chat.OfflineMessageRepo
import com.example.messenger.data.local.mapper.toDomain
import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.data.repository.cursor
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import com.example.messenger.ui.state.PrivateMessagesUiState
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PrivateMessagesViewModel(
    val chatId: Int,
    private val repository: OfflineMessageRepo,
    private val reauthorize: () -> Unit
) : ViewModel() {
    private val _uiState = MutableStateFlow(PrivateMessagesUiState())
    val uiState = _uiState.asStateFlow()
    private val searchRetry = MutableStateFlow(0)
    var visible = false
    private var runningPage = false
    private var runningSync = false

    init {
        viewModelScope.launch {
            combine(
                repository.observe(chatId),
                uiState.map { it.submittedSearchQuery }.distinctUntilChanged()
            ) { snapshot, query -> snapshot to query }
                .collect { (snapshot, query) ->
                    val rows = snapshot?.messages.orEmpty()
                    _uiState.update { state ->
                        val actualQuery = state.submittedSearchQuery
                        state.copy(
                            messages = rows.filter { it.inHistory }.map { it.toDomain() }.sortedBy { it.cursor },
                            searchResults = if (actualQuery != query || query.isBlank()) state.searchResults else {
                                rows.filter { it.text.contains(query, ignoreCase = true) }
                                    .map { it.toDomain() }.sortedBy { it.cursor }
                            },
                            pendingIds = rows.filter { it.status == "pending" || it.status == "sending" }
                                .mapTo(mutableSetOf()) { it.id },
                            cancellableIds = rows.filter {
                                it.isFromMe && !it.uncertain && (it.status == "pending" || it.status == "failed")
                            }.mapTo(mutableSetOf()) { it.id },
                            failedIds = rows.filter { it.status == "failed" }.mapTo(mutableSetOf()) { it.id },
                            lastSyncMillis = snapshot?.thread?.lastSyncMillis,
                            hasMoreMessages = snapshot?.thread?.beforeCursor != null
                        )
                    }
                }
        }
        observeSearch()
        viewModelScope.launch {
            val lastSync = repository.observe(chatId).first()?.thread?.lastSyncMillis
            if (lastSync == null || System.currentTimeMillis() - lastSync >= CACHE_TTL_MS) {
                sync()
            } else {
                _uiState.update { it.copy(isLoadingMessages = false) }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(POLL_INTERVAL_MS)
                if (visible && _uiState.value.syncError != NetworkError.Unauthorized) {
                    sync()
                }
            }
        }
    }

    fun refreshMessages() = sync(retryPaging = true)

    private fun sync(retryPaging: Boolean = false) {
        if (runningSync || runningPage) return
        if (_uiState.value.syncError == NetworkError.Unauthorized) reauthorize()
        runningSync = true
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                val result = repository.refresh(chatId)
                _uiState.update { state ->
                    val resetPaging = retryPaging && result is LoadResult.Success
                    state.copy(
                        syncError = (result as? LoadResult.Failure)?.error,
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
        if (state.loadError == NetworkError.Unauthorized) reauthorize()
        runningPage = true
        _uiState.update { it.copy(isLoadingMessages = true, loadError = null, loadFailed = false) }
        viewModelScope.launch {
            try {
                val error = (repository.older(chatId) as? LoadResult.Failure)?.error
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
        val text = _uiState.value.messageQuery.trim()
        if (text.isEmpty()) return false
        repository.enqueue(chatId, ChatMessage(text = text))
        _uiState.update { it.copy(messageQuery = "") }
        return true
    }

    fun cancelSend(messageId: String) {
        viewModelScope.launch { repository.cancel(chatId, messageId) }
    }

    fun retrySend(messageId: String) {
        reauthorize()
        viewModelScope.launch { repository.retry(chatId, messageId) }
    }

    fun updateSearchQuery(value: String) {
        _uiState.update {
            if (value == it.searchQuery) it else it.copy(
                searchQuery = value, submittedSearchQuery = value.trim(), searchResults = emptyList(), searchError = null
            )
        }
    }

    fun retrySearch() {
        if (_uiState.value.searchError == NetworkError.Unauthorized) reauthorize()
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
                    val error = (repository.search(chatId, query) as? LoadResult.Failure)?.error
                    _uiState.update { state ->
                        if (state.submittedSearchQuery == query) state.copy(searchError = error) else state
                    }
                }
        }
    }

    fun errorLabel(error: NetworkError?): String = when (error) {
        NetworkError.Unauthorized -> "Требуется авторизация"
        NetworkError.NotFound -> "Переписка недоступна"
        is NetworkError.Conflict -> "Переписка изменилась"
        is NetworkError.RateLimited -> "Слишком много запросов"
        NetworkError.Timeout -> "Сервер не ответил вовремя"
        NetworkError.Connection -> "Нет связи с сервером"
        NetworkError.InvalidData -> "Ошибка данных"
        else -> "Ошибка сервера"
    }

    companion object {
        const val CACHE_TTL_MS = 60_000L
        private const val POLL_INTERVAL_MS = 3_000L

        fun factory(chatId: Int, repository: OfflineMessageRepo, reauthorize: () -> Unit): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass == PrivateMessagesViewModel::class.java)
                    @Suppress("UNCHECKED_CAST")
                    return PrivateMessagesViewModel(chatId, repository, reauthorize) as T
                }
            }
    }
}
