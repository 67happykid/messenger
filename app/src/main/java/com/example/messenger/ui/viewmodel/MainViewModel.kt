package com.example.messenger.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.messenger.data.chat.DemoFavoriteChatsRepo
import com.example.messenger.domain.ChatRepo
import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import com.example.messenger.ui.state.MainOperationState
import com.example.messenger.ui.state.MainResult
import com.example.messenger.ui.state.MainUiState
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.TimeSource
import com.example.messenger.domain.ChatCachePolicy
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private class MainSearchSession(
    val params: ChatSearchParams,
    val scope: CoroutineScope,
    var automaticRefreshAttempted: Boolean = false
) {
    var snapshot: ChatSnapshot? = null

    val operation = MutableStateFlow<MainOperationState>(
        MainOperationState.Idle,
    )

    var operationJob: Job? = null
}

@OptIn(FlowPreview::class)
class MainViewModel(
    private val chatRepo: ChatRepo,
    private val favoriteChatsRepo: DemoFavoriteChatsRepo =
        DemoFavoriteChatsRepo(),
    private val clock: Clock = Clock.systemUTC(),
    private val cachePolicy: ChatCachePolicy = ChatCachePolicy()
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val onlyFavorites = MutableStateFlow(false)

    private val searchState = MutableStateFlow(MainUiState())
    private val retryWaitSeconds = MutableStateFlow(0)

    private var activeSession: MainSearchSession? = null
    private var retryTimerJob: Job? = null

    private fun observeTime(): Flow<Long> = flow {
        while (true) {
            emit(clock.millis())
            delay(1000L)
        }
    }

    private val normalizedQuery = searchQuery
        .map { query -> normalizeQuery(query) }
        .debounce { query ->
            if (query.isEmpty()) 0L else 300L
        }
        .distinctUntilChanged()

    val uiState: StateFlow<MainUiState> = combine(
        searchQuery,
        onlyFavorites,
        searchState,
        retryWaitSeconds
    ) { query, favorites, state, waitSeconds ->

        val matchesCurrentInput =
            state.searchQuery == normalizeQuery(query) &&
                    state.onlyFavorites == favorites

        if (matchesCurrentInput) {
            state.copy(
                searchQuery = query,
                retryWaitSeconds = waitSeconds
            )
        } else {
            MainUiState(
                searchQuery = query,
                onlyFavorites = favorites,
                retryWaitSeconds = waitSeconds
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    init {
        viewModelScope.launch {
            val favoriteIds =
                favoriteChatsRepo.loadFavoriteChatIds()

            combine(
                normalizedQuery,
                onlyFavorites
            ) { query, favorites ->

                ChatSearchParams(
                    query = query,
                    favoriteIds = if (favorites) {
                        favoriteIds
                    } else {
                        null
                    }
                )
            }
                .distinctUntilChanged()
                .collectLatest { params ->
                    observeSearch(params)
                }
        }
    }

    fun updateSearchQuery(value: String) {
        searchQuery.value = value
    }

    fun updateOnlyFavorites(value: Boolean) {
        onlyFavorites.value = value
    }

    fun loadData() {
        val session = currentSession() ?: return

        if (retryWaitSeconds.value > 0) {
            return
        }

        refresh(session)
    }

    fun loadNextPage() {
        val session = currentSession() ?: return
        val snapshot = session.snapshot ?: return

        if (snapshot.nextCursor == null) {
            return
        }

        if (session.operationJob?.isActive == true) {
            return
        }

        if (retryWaitSeconds.value > 0) {
            return
        }

        session.operation.value =
            MainOperationState.LoadingMore

        session.operationJob = session.scope.launch {
            when (val result = chatRepo.loadNext(session.params)) {
                is LoadResult.Success -> {
                    session.operation.value =
                        MainOperationState.Idle
                }

                is LoadResult.Failure -> {
                    startRetryTimer(result.error)

                    session.operation.value =
                        MainOperationState.LoadMoreError(
                            error = result.error
                        )
                }
            }
        }
    }

    private suspend fun observeSearch(
        params: ChatSearchParams
    ): Unit = coroutineScope {

        val session = MainSearchSession(
            params = params,
            scope = this
        )

        activeSession = session

        searchState.value = MainUiState(
            searchQuery = params.query,
            onlyFavorites = params.favoriteIds != null
        )

        try {
            launch {
                combine(
                    chatRepo.observe(params),
                    session.operation,
                    observeTime()
                ) { snapshot, operation, nowMillis ->

                    session.snapshot = snapshot

                    val result = when {
                        snapshot != null -> {
                            MainResult.Content(
                                snapshot = snapshot,
                                operation = operation,
                                isStale = cachePolicy.isStale(
                                    snapshot = snapshot,
                                    nowMillis = nowMillis
                                )
                            )
                        }

                        operation is MainOperationState.RefreshError &&
                                operation.error == NetworkError.Connection -> {
                            MainResult.Offline
                        }

                        operation is MainOperationState.RefreshError -> {
                            MainResult.Error(
                                error = operation.error
                            )
                        }

                        else -> MainResult.Loading
                    }

                    MainUiState(
                        searchQuery = params.query,
                        onlyFavorites = params.favoriteIds != null,
                        result = result
                    )
                }.collect { state ->
                    searchState.value = state

                    val content = state.result as? MainResult.Content

                    if (content != null && !content.isStale) {
                        session.automaticRefreshAttempted = false
                    }

                    val needsRefresh =
                        content == null || content.isStale

                    val requestIsRunning =
                        session.operationJob?.isActive == true

                    if (
                        needsRefresh &&
                        !session.automaticRefreshAttempted &&
                        !requestIsRunning
                    ) {
                        session.automaticRefreshAttempted = true
                        refresh(session)
                    }
                }
            }

            awaitCancellation()
        } finally {
            if (activeSession === session) {
                activeSession = null
            }
        }
    }

    private fun refresh(
        session: MainSearchSession
    ) {
        if (session.operationJob?.isActive == true) {
            return
        }

        session.operation.value =
            MainOperationState.Refreshing

        session.operationJob = session.scope.launch {
            retryWaitSeconds.first { seconds ->
                seconds == 0
            }

            when (val result = chatRepo.refresh(session.params)) {
                is LoadResult.Success -> {
                    session.operation.value =
                        MainOperationState.Idle
                }

                is LoadResult.Failure -> {
                    startRetryTimer(result.error)

                    session.operation.value =
                        MainOperationState.RefreshError(
                            error = result.error
                        )
                }
            }
        }
    }

    private fun currentSession(): MainSearchSession? {
        val session = activeSession ?: return null

        val matchesCurrentInput =
            session.params.query == normalizeQuery(searchQuery.value) &&
                    (session.params.favoriteIds != null) ==
                    onlyFavorites.value

        return session.takeIf { matchesCurrentInput }
    }

    private fun startRetryTimer(
        error: NetworkError
    ) {
        if (error !is NetworkError.RateLimited) {
            return
        }

        retryTimerJob?.cancel()

        val waitMillis = (
                error.retryAfterMillis ?: 3000L
                ).coerceAtLeast(0L)

        val startedAt = TimeSource.Monotonic.markNow()

        retryWaitSeconds.value = secondsRemaining(waitMillis)

        retryTimerJob = viewModelScope.launch {
            while (true) {
                val remaining = (
                        waitMillis - startedAt.elapsedNow().inWholeMilliseconds
                        ).coerceAtLeast(0L)

                retryWaitSeconds.value =
                    secondsRemaining(remaining)

                if (remaining == 0L) {
                    break
                }

                delay(minOf(remaining, 1000L))
            }
        }
    }

    private fun secondsRemaining(
        millis: Long
    ): Int {
        if (millis <= 0L) {
            return 0
        }

        return ((millis - 1L) / 1000L + 1L)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
    }

    private fun normalizeQuery(
        query: String
    ): String {
        return query.trim().lowercase(Locale.ROOT)
    }

    companion object {
        fun factory(
            chatRepo: ChatRepo
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                MainViewModel(
                    chatRepo = chatRepo
                )
            }
        }
    }
}