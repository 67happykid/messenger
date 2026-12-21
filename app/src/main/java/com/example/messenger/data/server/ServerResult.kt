package com.example.messenger.data.server

import java.time.Instant

internal sealed interface ServerResult<out T> {
    data class Success<T>(val value: T) : ServerResult<T>
    data class Failure(val error: ServerFailure) : ServerResult<Nothing>
}

internal sealed interface ServerFailure {
    data object Storage : ServerFailure
    data object Unauthorized : ServerFailure
    data object NotFound : ServerFailure
    data class Conflict(val staleCursor: Boolean) : ServerFailure
    data class RateLimited(val retryAt: Instant) : ServerFailure
    data object ServerError : ServerFailure
    data object Unavailable : ServerFailure
    data object TimedOut : ServerFailure
    data object InvalidData : ServerFailure
}
