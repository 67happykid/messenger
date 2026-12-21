package com.example.messenger.domain

import kotlinx.coroutines.flow.Flow

interface ChatRepo {

    fun observe(
        params: ChatSearchParams
    ): Flow<ChatSnapshot?>

    suspend fun refresh(
        params: ChatSearchParams
    ): LoadResult<Unit>

    suspend fun loadNext(
        params: ChatSearchParams
    ): LoadResult<Unit>
}