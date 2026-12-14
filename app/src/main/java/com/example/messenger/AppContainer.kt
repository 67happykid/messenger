package com.example.messenger

import com.example.messenger.data.chat.MemoryChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatRepo
import com.example.messenger.data.chat.NetworkMessageRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(
    baseUrl: String = "http://127.0.0.1:8080/api/",
    enableNetworkLogging: Boolean = false,
    private val demoToken: String = "demo-token"
) {

    val tokens = MemoryTokenProvider(
        initialToken = demoToken
    )

    fun reauthorizeDemo() = tokens.update(demoToken)

    private val chatApi = NetworkClient.createChatApi(
        baseUrl = baseUrl,
        tokenProvider = tokens,
        enableLogging = enableNetworkLogging
    )

    private val remoteChatSource = RemoteChatDataSource(
        api = chatApi
    )

    val messageRepo = NetworkMessageRepo(
        chatApi,
        remoteChatSource,
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    private val localChatSource = MemoryChatLocalSource()

    val chatRepo: ChatRepo = NetworkChatRepo(
        remote = remoteChatSource,
        local = localChatSource,
        pageSize = 2
    )
}
