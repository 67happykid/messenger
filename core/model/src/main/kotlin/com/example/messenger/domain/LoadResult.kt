package com.example.messenger.domain

sealed interface LoadResult<out T> {

    data class Success<T>(
        val value: T
    ) : LoadResult<T>

    data class Failure(
        val error: NetworkError
    ) : LoadResult<Nothing>
}