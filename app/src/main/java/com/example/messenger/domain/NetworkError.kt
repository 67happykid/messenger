package com.example.messenger.domain

sealed interface NetworkError {

    data object Unauthorized : NetworkError

    data object NotFound : NetworkError

    data class Conflict(
        val reloadAllowed: Boolean
    ) : NetworkError

    data class RateLimited(
        val retryAfterMillis: Long?
    ) : NetworkError

    data object Connection : NetworkError

    data object Timeout : NetworkError

    data object Unavailable : NetworkError

    data object InvalidData : NetworkError
}