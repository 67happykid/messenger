package com.example.messenger.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.messenger.data.chat.NetworkMessageRepo
import com.example.messenger.data.chat.RemoteMessage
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PrivateMessagesViewModel(
    private val chatId: Int,
    private val repository: NetworkMessageRepo,
    private val reauthorize: () -> Unit
) : ViewModel() {
    private val _uiState = MutableStateFlow(PrivateMessagesUiState())
    val uiState = _uiState.asStateFlow()

    private val historyRevision = MutableStateFlow(0L)
    private var initialPageLoaded = false
    private var nextCursor: Long? = null
    private var latestSequence = 0L

    init {
        observeSearch()
        viewModelScope.launch {
            combine(repository.outbox, repository.acknowledgements) { queue, sent ->
                queue.filter { it.chatId == chatId } to sent[chatId].orEmpty()
            }.collect { (queue, sent) ->
                val confirmed = sent.map { it.message }
                val optimistic = queue.map { it.message }
                val previous = _uiState.value.pendingIds + _uiState.value.failedIds
                _uiState.update { state ->
                    state.copy(
                        messages = merge(state.messages.filterNot { it.id in previous }, optimistic + confirmed),
                        pendingIds = queue.filter { it.error == null }.mapTo(mutableSetOf()) { it.message.id },
                        failedIds = queue.filter { it.error != null }.mapTo(mutableSetOf()) { it.message.id }
                    )
                }
                if (confirmed.any { it.id in previous }) historyRevision.update { it + 1 }
            }
        }
        loadPage()
        viewModelScope.launch {
            while (true) {
                delay(3_000)
                if (initialPageLoaded) {
                    when (val result = repository.load(chatId, after = latestSequence)) {
                        is LoadResult.Success -> {
                            if (result.value.messages.isNotEmpty()) {
                                advanceSyncCursor(result.value.messages)
                                _uiState.update { state ->
                                    state.copy(messages = merge(state.messages, result.value.messages.map { it.message }))
                                }
                                historyRevision.update { it + 1 }
                            }
                        }
                        is LoadResult.Failure -> Unit
                    }
                }
            }
        }
    }

    private fun advanceSyncCursor(messages: List<RemoteMessage>) {
        latestSequence = maxOf(latestSequence, messages.maxOfOrNull { it.sequence } ?: 0L)
    }

    fun loadMoreMessages() {
        val state = _uiState.value
        if (state.isLoadingMessages || (initialPageLoaded && nextCursor == null)) return
        if (state.loadError == NetworkError.Unauthorized) reauthorize()
        if ((state.loadError as? NetworkError.Conflict)?.reloadAllowed == true) {
            nextCursor = null
        }
        loadPage()
    }

    private fun loadPage() {
        _uiState.update { it.copy(isLoadingMessages = true, loadFailed = false, loadError = null) }
        val before = nextCursor
        viewModelScope.launch {
            try {
                when (val result = repository.load(chatId, before = before)) {
                    is LoadResult.Success -> {
                        val page = result.value
                        nextCursor = page.nextCursor
                        if (!initialPageLoaded) advanceSyncCursor(page.messages)
                        initialPageLoaded = true
                        _uiState.update { state ->
                            state.copy(
                                messages = merge(state.messages, page.messages.map { it.message }),
                                hasMoreMessages = nextCursor != null
                            )
                        }
                    }
                    is LoadResult.Failure -> _uiState.update {
                        it.copy(loadFailed = true, loadError = result.error)
                    }
                }
            } finally {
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
        val message = ChatMessage(text = text)
        _uiState.update { state ->
            state.copy(
                messages = state.messages + message,
                pendingIds = state.pendingIds + message.id,
                messageQuery = ""
            )
        }
        repository.enqueue(chatId, message)
        return true
    }

    fun retrySend(messageId: String) {
        if (repository.outbox.value.any { it.message.id == messageId && it.error == NetworkError.Unauthorized }) {
            reauthorize()
        }
        repository.retry(messageId)
    }

    fun updateSearchQuery(value: String) {
        _uiState.update {
            if (it.searchQuery == value) it else it.copy(
                searchQuery = value, submittedSearchQuery = "", searchResults = emptyList(), searchError = null
            )
        }
    }

    fun retrySearch() {
        if (_uiState.value.searchError == NetworkError.Unauthorized) reauthorize()
        historyRevision.update { it + 1 }
    }

    @OptIn(FlowPreview::class)
    private fun observeSearch() {
        val query = uiState.map { it.searchQuery }.distinctUntilChanged()
            .debounce { if (it.isBlank()) 0L else 300L }
        viewModelScope.launch {
            combine(query, historyRevision) { input, revision -> input to revision }
                .collectLatest { (input, revision) ->
                    val normalized = input.trim()
                    if (normalized.isEmpty()) return@collectLatest
                    val result = repository.load(chatId, query = normalized)
                    _uiState.update { state ->
                        if (state.searchQuery != input || historyRevision.value != revision) state
                        else when (result) {
                            is LoadResult.Success -> state.copy(
                                submittedSearchQuery = normalized,
                                searchResults = result.value.messages.map { it.message },
                                searchError = null
                            )
                            is LoadResult.Failure -> state.copy(searchError = result.error)
                        }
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
        fun factory(chatId: Int, repository: NetworkMessageRepo, reauthorize: () -> Unit): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass == PrivateMessagesViewModel::class.java)
                    @Suppress("UNCHECKED_CAST")
                    return PrivateMessagesViewModel(chatId, repository, reauthorize) as T
                }
            }

        private fun merge(current: List<ChatMessage>, newer: List<ChatMessage>): List<ChatMessage> =
            (current + newer).associateBy { it.id }.values.sortedBy { it.cursor }
    }
}
