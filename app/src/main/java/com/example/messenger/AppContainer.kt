package com.example.messenger

import com.example.messenger.data.chat.MemoryChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatRepo

class AppContainer(
    baseUrl: String = "http://10.0.2.2:8080/api/",
    enableNetworkLogging: Boolean = false
) {

    val tokens = MemoryTokenProvider(
        initialToken = "demo-token"
    )

    private val chatApi = NetworkClient.createChatApi(
        baseUrl = baseUrl,
        tokenProvider = tokens,
        enableLogging = enableNetworkLogging
    )

    private val remoteChatSource = RemoteChatDataSource(
        api = chatApi
    )

    private val localChatSource = MemoryChatLocalSource()

    val chatRepo: ChatRepo = NetworkChatRepo(
        remote = remoteChatSource,
        local = localChatSource,
        pageSize = 2
    )
}