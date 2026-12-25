package com.example.messenger.data.server

import com.example.messenger.domain.server.*
internal sealed interface ServerResult<out T> {
    data class Success<T>(val value: T) : ServerResult<T>
    data class Failure(val error: ServerFailure) : ServerResult<Nothing>
}
