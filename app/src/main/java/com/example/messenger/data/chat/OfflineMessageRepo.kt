package com.example.messenger.data.chat

import androidx.room.withTransaction
import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.local.mapper.toDomain
import com.example.messenger.data.local.mapper.toEntity
import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class OfflineMessageRepo(
    private val database: MessengerDatabase,
    private val remote: NetworkMessageRepo,
    private val scope: CoroutineScope
) {
    private val dao = database.messageDao()
    private val network = Mutex()

    init {
        scope.launch {
            while (true) {
                for (entry in dao.pending()) {
                    network.withLock { deliver(entry) }
                }
                delay(3_000)
            }
        }
    }

    fun observe(chatId: Int) = dao.observe(chatId)

    fun enqueue(chatId: Int, message: ChatMessage) {
        scope.launch {
            database.withTransaction {
                dao.ensureThread(MessageThreadEntity(chatId))
                dao.upsertMessages(listOf(MessageEntity(
                    chatId, message.id, null, message.text, true, message.timestamp, "pending", true
                )))
            }
        }
    }

    suspend fun retry(chatId: Int, id: String) = dao.retry(chatId, id)

    suspend fun refresh(chatId: Int): LoadResult<Unit> = read(chatId, Request.Refresh)
    suspend fun older(chatId: Int): LoadResult<Unit> = read(chatId, Request.Older)
    suspend fun search(chatId: Int, query: String): LoadResult<Unit> = read(chatId, Request.Search(query))

    private suspend fun read(chatId: Int, request: Request): LoadResult<Unit> = network.withLock {
        val thread = dao.thread(chatId) ?: MessageThreadEntity(chatId)
        if (request == Request.Older && thread.beforeCursor == null) return@withLock LoadResult.Success(Unit)
        val result = fetch(thread, request)
        val reset = when (result) {
            is LoadResult.Failure -> (result.error as? NetworkError.Conflict)?.reloadAllowed == true
            is LoadResult.Success -> thread.generation != null && result.value.generation != null &&
                    result.value.generation != thread.generation
        }
        if (reset) {
            when (val fresh = remote.load(chatId)) {
                is LoadResult.Failure -> return@withLock fresh
                is LoadResult.Success -> save(
                    MessageThreadEntity(chatId), fresh.value, Request.Refresh, replace = true
                )
            }
            if (request is Request.Search) {
                val current = dao.thread(chatId) ?: MessageThreadEntity(chatId)
                return@withLock persist(current, request, fetch(current, request))
            }
            return@withLock LoadResult.Success(Unit)
        }
        persist(thread, request, result)
    }

    private suspend fun fetch(thread: MessageThreadEntity, request: Request): LoadResult<RemoteMessagePage> =
        remote.load(
            chatId = thread.chatId,
            before = thread.beforeCursor.takeIf { request == Request.Older },
            after = thread.afterCursor.takeIf { request == Request.Refresh && thread.lastSyncMillis != null },
            query = (request as? Request.Search)?.query,
            generation = thread.generation
        )

    private suspend fun persist(
        thread: MessageThreadEntity,
        request: Request,
        result: LoadResult<RemoteMessagePage>
    ): LoadResult<Unit> = when (result) {
        is LoadResult.Failure -> result
        is LoadResult.Success -> {
            save(thread, result.value, request, replace = false)
            LoadResult.Success(Unit)
        }
    }

    private suspend fun save(
        thread: MessageThreadEntity,
        page: RemoteMessagePage,
        request: Request,
        replace: Boolean
    ) = database.withTransaction {
        dao.ensureThread(thread)
        if (replace) dao.deleteSynced(thread.chatId)
        val search = request is Request.Search
        val visibleIds = if (search) dao.historyIds(thread.chatId).toSet() else emptySet()
        dao.upsertMessages(page.messages.map {
            it.toEntity(thread.chatId, inHistory = !search || it.message.id in visibleIds)
        })

        val firstPage = request == Request.Refresh && thread.lastSyncMillis == null
        dao.upsertThread(thread.copy(
            generation = page.generation ?: thread.generation,
            beforeCursor = if (firstPage || request == Request.Older) page.nextCursor else thread.beforeCursor,
            afterCursor = if (request == Request.Refresh) {
                maxOf(thread.afterCursor, page.messages.maxOfOrNull { it.sequence } ?: 0L)
            } else thread.afterCursor,
            lastSyncMillis = if (request == Request.Refresh) System.currentTimeMillis() else thread.lastSyncMillis
        ))
    }

    private suspend fun deliver(entry: MessageEntity) {
        when (val result = remote.sendNow(entry.chatId, entry.toDomain())) {
            is LoadResult.Success ->
                dao.upsertMessages(listOf(result.value.toEntity(entry.chatId, inHistory = true)))
            is LoadResult.Failure -> when (result.error) {
                NetworkError.Connection, NetworkError.Timeout, NetworkError.Unavailable,
                is NetworkError.RateLimited -> Unit
                else -> dao.upsertMessages(listOf(entry.copy(
                    status = "failed",
                    failureReason = if (result.error == NetworkError.Unauthorized) "authorization" else "request"
                )))
            }
        }
    }

    private sealed interface Request {
        data object Refresh : Request
        data object Older : Request
        data class Search(val query: String) : Request
    }
}
