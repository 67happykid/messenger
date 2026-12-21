package com.example.messenger.data.chat

import androidx.room.withTransaction
import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.local.entity.MessageNotice
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.local.mapper.toEntity
import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import kotlinx.coroutines.sync.withLock

class OfflineMessageRepo(
    private val database: MessengerDatabase,
    private val remote: NetworkMessageRepo,
    private val outbox: MessageOutbox,
    private val network: MessageLocks
) {
    private val dao = database.messageDao()

    fun observe(chatId: Int) = dao.observe(chatId)

    fun enqueue(chatId: Int, message: ChatMessage) = outbox.enqueue(chatId, message)

    suspend fun retry(chatId: Int, id: String) = outbox.retry(chatId, id)

    suspend fun cancel(chatId: Int, id: String) = outbox.cancel(chatId, id)

    suspend fun refresh(chatId: Int, title: String? = null): LoadResult<Unit> {
        do {
            val request = Request.Refresh(title)
            val result = read(chatId, request)
            if (result is LoadResult.Failure) return result
        } while (request.hasMore)
        return LoadResult.Success(Unit)
    }
    suspend fun older(chatId: Int): LoadResult<Unit> = read(chatId, Request.Older)
    suspend fun search(chatId: Int, query: String): LoadResult<Unit> = read(chatId, Request.Search(query))

    private suspend fun read(chatId: Int, request: Request): LoadResult<Unit> = network.forChat(chatId).withLock {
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
                    MessageThreadEntity(chatId), fresh.value, Request.Refresh(null), replace = true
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
            after = thread.afterCursor.takeIf { request is Request.Refresh && thread.lastSyncMillis != null },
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

        val firstPage = request is Request.Refresh && thread.lastSyncMillis == null
        if (request is Request.Refresh && !firstPage) {
            request.hasMore = page.messages.size == UPDATE_LIMIT &&
                    page.messages.any { it.sequence > thread.afterCursor }
        }
        if (request is Request.Refresh && !firstPage && request.title != null) {
            val incoming = page.messages.filter { !it.message.isFromMe && it.sequence > thread.afterCursor }
            dao.addNotices(incoming.map { MessageNotice(thread.chatId, it.message.id, request.title) })
        }
        dao.upsertThread(thread.copy(
            generation = page.generation ?: thread.generation,
            beforeCursor = if (firstPage || request == Request.Older) page.nextCursor else thread.beforeCursor,
            afterCursor = if (request is Request.Refresh) {
                maxOf(thread.afterCursor, page.messages.maxOfOrNull { it.sequence } ?: 0L)
            } else thread.afterCursor,
            lastSyncMillis = if (request is Request.Refresh) System.currentTimeMillis() else thread.lastSyncMillis
        ))
    }

    private sealed interface Request {
        class Refresh(val title: String?) : Request {
            var hasMore = false
        }
        data object Older : Request
        data class Search(val query: String) : Request
    }
}
