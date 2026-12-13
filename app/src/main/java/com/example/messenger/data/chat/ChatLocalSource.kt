package com.example.messenger.data.chat

import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.ChatSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

interface ChatLocalSource {

    fun observe(
        params: ChatSearchParams
    ): Flow<ChatSnapshot?>

    suspend fun read(
        params: ChatSearchParams
    ): ChatSnapshot?

    suspend fun save(
        params: ChatSearchParams,
        snapshot: ChatSnapshot
    )
}

class MemoryChatLocalSource : ChatLocalSource {

    private val snapshots = MutableStateFlow(
        emptyMap<ChatSearchParams, ChatSnapshot>()
    )

    override fun observe(
        params: ChatSearchParams
    ): Flow<ChatSnapshot?> {
        return snapshots
            .map { cache -> cache[params] }
            .distinctUntilChanged()
    }

    override suspend fun read(
        params: ChatSearchParams
    ): ChatSnapshot? {
        return snapshots.value[params]
    }

    override suspend fun save(
        params: ChatSearchParams,
        snapshot: ChatSnapshot
    ) {
        snapshots.update { cache ->
            cache + (params to snapshot)
        }
    }
}