package com.example.messenger

import android.content.Context
import com.example.messenger.data.chat.NetworkMessageRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.example.messenger.data.local.openMessengerDatabase
import com.example.messenger.data.chat.OfflineMessageRepo
import com.example.messenger.data.local.RoomChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatRepo
import com.example.messenger.data.sync.ChatSyncRepo
import kotlinx.coroutines.sync.Mutex
import com.example.messenger.background.ChatSyncScheduler

class AppContainer(
    context: Context,
    baseUrl: String = "http://localhost:8080/api/",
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

    private val database = openMessengerDatabase(
        context = context,
        peerDemo = demoToken == "demo-peer-token"
    )

    private val messageScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO
    )

    val messageRepo = OfflineMessageRepo(
        database,
        NetworkMessageRepo(
            chatApi,
            remoteChatSource,
            messageScope,
            startMemoryOutbox = false
        ),
        messageScope
    )

    val syncOperationDao = database.syncOperationDao()

    private val localChatSource = RoomChatLocalSource(
        chatDao = database.chatDao()
    )

    private val chatLoadingMutex = Mutex()

    val chatRepo: ChatRepo = NetworkChatRepo(
        remote = remoteChatSource,
        local = localChatSource,
        pageSize = 2,
        loadingMutex = chatLoadingMutex
    )

    val chatSyncRepo = ChatSyncRepo(
        remote = remoteChatSource,
        local = localChatSource,
        loadingMutex = chatLoadingMutex,
        pageSize = 2
    )

    val chatSyncScheduler = ChatSyncScheduler(
        context = context.applicationContext,
        operationDao = syncOperationDao
    )
}