package com.example.messenger.data.sync

import com.example.messenger.background.MessageNotifications
import com.example.messenger.background.MessageSyncScheduler
import com.example.messenger.data.chat.MessageOutbox
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.di.MessageScope
import com.example.messenger.domain.ChatSummary
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import com.example.messenger.domain.message.MessageRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Singleton
class MessageSyncCoordinator @Inject constructor(
    private val scheduler: MessageSyncScheduler,
    private val messageOutbox: MessageOutbox,
    private val messageNotifications: MessageNotifications,
    private val remoteChatSource: RemoteChatDataSource,
    private val messageRepo: MessageRepository,
    @MessageScope private val messageScope: CoroutineScope
) {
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
}
