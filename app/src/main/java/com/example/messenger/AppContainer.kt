package com.example.messenger

import android.content.Context
import com.example.messenger.background.MessageNotifications
import com.example.messenger.background.MessageSyncScheduler
import com.example.messenger.domain.ChatSummary
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.messenger.data.chat.MessageOutbox
import com.example.messenger.data.local.openMessengerDatabase
import com.example.messenger.data.chat.OfflineMessageRepo
import com.example.messenger.data.local.RoomChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatRepo
import com.example.messenger.data.chat.NetworkMessageRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.example.messenger.data.chat.MessageLocks
import com.example.messenger.data.sync.ChatSyncRepo
import kotlinx.coroutines.sync.Mutex
import com.example.messenger.background.ChatSyncScheduler

class AppContainer(
    context: Context,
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

    private val database = openMessengerDatabase(context, peerDemo = demoToken == "demo-peer-token")
    private val messageScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val scheduler = MessageSyncScheduler(context, if (demoToken == "demo-peer-token") "peer" else "main")
    val messageNotifications = MessageNotifications(context, database.messageDao(), scheduler.profile, messageScope)
    private val remoteMessages = NetworkMessageRepo(
        chatApi, remoteChatSource, messageScope, startMemoryOutbox = false
    )
    private val messageNetwork = MessageLocks()
    val messageOutbox = MessageOutbox(database, remoteMessages, scheduler, messageScope, messageNetwork)
    val messageRepo = OfflineMessageRepo(database, remoteMessages, messageOutbox, messageNetwork)

    fun startMessages() {
        scheduler.start()
        messageScope.launch {
            messageOutbox.restoreQueue()
            messageNotifications.publishOutstanding()
        }
    }

    suspend fun forEachChat(action: suspend (ChatSummary) -> Unit): NetworkError? {
        var cursor: String? = null
        val visited = mutableSetOf<String?>()
        do {
            if (!visited.add(cursor)) return NetworkError.InvalidData
            when (val result = remoteChatSource.search(query = "", cursor = cursor)) {
                is LoadResult.Failure -> return result.error
                is LoadResult.Success -> {
                    for (chat in result.value.items) action(chat)
                    cursor = result.value.nextCursor
                }
            }
        } while (cursor != null)
        return null
    }

    suspend fun pollOtherChats() {
        while (true) {
            val error = forEachChat { chat ->
                if (messageNotifications.visibleChat != chat.id) {
                    messageRepo.refresh(chat.id, chat.title)
                    messageNotifications.publish(chat.id)
                }
            }
            delay(if (error == null) 3_000L else 15_000L)
        }
    }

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