package com.example.messenger.data.network

import com.example.messenger.data.chat.RemoteMessage
import com.example.messenger.data.chat.RemoteMessagePage
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.message.Message

interface MessageRemoteDataSource {
    suspend fun load(
        chatId: Int,
        before: Long? = null,
        after: Long? = null,
        query: String? = null,
        generation: String? = null
    ): LoadResult<RemoteMessagePage>

    suspend fun sendNow(
        chatId: Int,
        message: Message,
        onUncertain: () -> Unit = {}
    ): LoadResult<RemoteMessage>
}
