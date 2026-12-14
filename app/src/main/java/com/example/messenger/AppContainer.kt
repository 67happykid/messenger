package com.example.messenger

import android.content.Context
import androidx.room.Room
import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.local.RoomChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatRepo
import com.example.messenger.data.local.migration.MIGRATION_1_2
import com.example.messenger.data.local.migration.MIGRATION_2_3
import com.example.messenger.data.sync.ChatSyncRepo
import kotlinx.coroutines.sync.Mutex
import com.example.messenger.background.ChatSyncScheduler

class AppContainer(
    context: Context,
    baseUrl: String = "http://localhost:8080/api/",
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

    private val database = Room.databaseBuilder(
        context.applicationContext,
        MessengerDatabase::class.java,
        "messenger.db"
    ).addMigrations(
        MIGRATION_1_2,
        MIGRATION_2_3
    ).build()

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