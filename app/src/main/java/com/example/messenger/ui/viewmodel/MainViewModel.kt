package com.example.messenger.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.messenger.data.chat.DemoChatsRepo
import com.example.messenger.data.chat.DemoFavoriteChatsRepo
import com.example.messenger.domain.ChatSummary
import com.example.messenger.ui.state.MainContentState
import com.example.messenger.ui.state.MainUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private data class MainDataState(
    val chats: List<ChatSummary> = emptyList(),
    val favoriteChatIds: Set<Int> = emptySet(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

private data class MainSearchRequest(
    val data: MainDataState,
    val query: String,
    val onlyFavorites: Boolean
)

@OptIn(
    FlowPreview::class,
    ExperimentalCoroutinesApi::class
)
class MainViewModel(
    private val chatsRepo: DemoChatsRepo = DemoChatsRepo(),
    private val favoriteChatsRepo: DemoFavoriteChatsRepo =
        DemoFavoriteChatsRepo()
) : ViewModel() {

    private val _dataState = MutableStateFlow(MainDataState())
    private val _searchQuery = MutableStateFlow("")
    private val _onlyFavorites = MutableStateFlow(false)

    private var loadingJob: Job? = null

    private val normalizedQuery = _searchQuery
        .map { query -> query.trim() }
        .debounce { query ->
            if (query.isEmpty()) 0L else 300L
        }
        .distinctUntilChanged()

    private val searchResults: Flow<MainUiState> = combine(
        _dataState,
        normalizedQuery,
        _onlyFavorites
    ) { data, query, onlyFavorites ->
        MainSearchRequest(
            data = data,
            query = query,
            onlyFavorites = onlyFavorites
        )
    }.flatMapLatest { request ->
        search(request)
    }

    val uiState: StateFlow<MainUiState> = combine(
        _searchQuery,
        _onlyFavorites,
        searchResults
    ) { query, onlyFavorites, result ->
        val matchesCurrentInput =
            result.searchQuery == query.trim() &&
                    result.onlyFavorites == onlyFavorites

        if (matchesCurrentInput) {
            result.copy(searchQuery = query)
        } else {
            MainUiState(
                searchQuery = query,
                onlyFavorites = onlyFavorites,
                contentState = MainContentState.LOADING
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    init {
        loadData()
    }

    fun updateSearchQuery(value: String) {
        _searchQuery.value = value
    }

    fun updateOnlyFavorites(value: Boolean) {
        _onlyFavorites.value = value
    }

    fun loadData() {
        loadingJob?.cancel()

        _dataState.value = MainDataState()

        loadingJob = viewModelScope.launch {
            try {
                val (chats, favorites) = coroutineScope {
                    val chatsDeferred = async {
                        chatsRepo.loadChats()
                    }

                    val favoritesDeferred = async {
                        favoriteChatsRepo.loadFavoriteChatIds()
                    }

                    chatsDeferred.await() to favoritesDeferred.await()
                }

                _dataState.value = MainDataState(
                    chats = chats,
                    favoriteChatIds = favorites,
                    isLoading = false
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _dataState.value = MainDataState(
                    isLoading = false,
                    errorMessage = "Не удалось загрузить список чатов"
                )
            }
        }
    }

    private fun search(
        request: MainSearchRequest
    ): Flow<MainUiState> = flow {
        val data = request.data

        val baseState = MainUiState(
            searchQuery = request.query,
            onlyFavorites = request.onlyFavorites
        )

        if (data.isLoading) {
            emit(baseState)
            return@flow
        }

        if (data.errorMessage != null) {
            emit(
                baseState.copy(
                    contentState = MainContentState.ERROR,
                    errorMessage = data.errorMessage
                )
            )
            return@flow
        }

        if (data.chats.isEmpty()) {
            emit(
                baseState.copy(
                    contentState = MainContentState.EMPTY
                )
            )
            return@flow
        }

        emit(baseState)

        val foundChats = chatsRepo.searchChats(
            chats = data.chats,
            query = request.query,
            onlyFavorites = request.onlyFavorites,
            favoriteChatIds = data.favoriteChatIds
        )

        emit(
            baseState.copy(
                visibleChats = foundChats,
                contentState = if (foundChats.isEmpty()) {
                    MainContentState.EMPTY_SEARCH
                } else {
                    MainContentState.CONTENT
                }
            )
        )
    }.catch { exception ->
        if (exception is CancellationException) {
            throw exception
        }

        emit(
            MainUiState(
                searchQuery = request.query,
                onlyFavorites = request.onlyFavorites,
                contentState = MainContentState.ERROR,
                errorMessage = "Не удалось выполнить поиск"
            )
        )
    }
}