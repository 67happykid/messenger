package com.example.messenger.ui.state

import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.domain.ChatSummary
import com.example.messenger.domain.NetworkError

enum class MainContentState {
    LOADING,
    CONTENT,
    EMPTY,
    EMPTY_SEARCH,
    ERROR,
    OFFLINE
}

sealed interface MainResult {

    data object Loading : MainResult

    data object Offline : MainResult

    data class Error(
        val error: NetworkError
    ) : MainResult

    data class Content(
        val snapshot: ChatSnapshot,
        val operation: MainOperationState =
            MainOperationState.Idle,
        val isStale: Boolean = true
    ) : MainResult
}

sealed interface MainOperationState {

    data object Idle : MainOperationState

    data object Refreshing : MainOperationState

    data object LoadingMore : MainOperationState

    data class RefreshError(
        val error: NetworkError
    ) : MainOperationState

    data class LoadMoreError(
        val error: NetworkError
    ) : MainOperationState
}

data class MainUiState(
    val searchQuery: String = "",
    val onlyFavorites: Boolean = false,
    val result: MainResult = MainResult.Loading,
    val retryWaitSeconds: Int = 0
) {

    val visibleChats: List<ChatSummary>
        get() = when (val current = result) {
            is MainResult.Content -> current.snapshot.items
            MainResult.Loading,
            MainResult.Offline,
            is MainResult.Error -> emptyList()
        }

    val contentState: MainContentState
        get() = when (val current = result) {
            MainResult.Loading -> MainContentState.LOADING

            MainResult.Offline -> MainContentState.OFFLINE

            is MainResult.Error -> MainContentState.ERROR

            is MainResult.Content -> {
                when {
                    current.snapshot.items.isNotEmpty() ->
                        MainContentState.CONTENT

                    searchQuery.isNotBlank() || onlyFavorites ->
                        MainContentState.EMPTY_SEARCH

                    else ->
                        MainContentState.EMPTY
                }
            }
        }

    val error: NetworkError?
        get() = when (val current = result) {
            MainResult.Loading -> null

            MainResult.Offline -> NetworkError.Connection

            is MainResult.Error -> current.error

            is MainResult.Content -> {
                when (val operation = current.operation) {
                    is MainOperationState.RefreshError ->
                        operation.error

                    is MainOperationState.LoadMoreError ->
                        operation.error

                    MainOperationState.Idle,
                    MainOperationState.Refreshing,
                    MainOperationState.LoadingMore -> null
                }
            }
        }

    val errorMessage: String?
        get() = error?.toUserMessage()
}

fun NetworkError.toUserMessage(): String {
    return when (this) {
        NetworkError.Unauthorized ->
            "Войдите в аккаунт ещё раз"

        NetworkError.NotFound ->
            "Запрошенные данные не найдены"

        is NetworkError.Conflict ->
            "Данные изменились. Требуется разрешить конфликт"

        is NetworkError.RateLimited ->
            "Слишком много запросов. Подождите перед повтором"

        NetworkError.Connection ->
            "Не удалось соединиться с сервером"

        NetworkError.Timeout ->
            "Сервер не ответил вовремя. Попробуйте ещё раз"

        NetworkError.Unavailable ->
            "Сервер временно недоступен"

        NetworkError.InvalidData ->
            "Не удалось прочитать данные сервера"
    }
}