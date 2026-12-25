package com.example.messenger.data.chat

import com.example.messenger.domain.message.MessageError
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import com.example.messenger.data.local.MessageLocalDataSource
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.network.MessageRemoteDataSource
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import com.example.messenger.domain.message.Message
import com.example.messenger.domain.message.MessageRepository
import kotlinx.coroutines.sync.withLock

@Singleton
class OfflineMessageRepo @Inject constructor(
    private val local: MessageLocalDataSource,
    private val remote: MessageRemoteDataSource,
    private val outbox: MessageOutbox,
    private val network: MessageLocks,
    private val clock: Clock
) : MessageRepository {
    override fun observe(chatId: Int) = local.observe(chatId)

    override fun enqueue(chatId: Int, message: Message) = outbox.enqueue(chatId, message)

    override suspend fun retry(chatId: Int, id: String) = outbox.retry(chatId, id)

    override suspend fun cancel(chatId: Int, id: String) = outbox.cancel(chatId, id)

    override suspend fun refresh(chatId: Int, title: String?): MessageError? {
        do {
            val request = Request.Refresh(title)
            val result = read(chatId, request)
            if (result is LoadResult.Failure) return result.error.asMessageError()
        } while (request.hasMore)
        return null
    }

    override suspend fun older(chatId: Int): MessageError? =
        (read(chatId, Request.Older) as? LoadResult.Failure)?.error?.asMessageError()

    override suspend fun search(chatId: Int, query: String): MessageError? =
        (read(chatId, Request.Search(query)) as? LoadResult.Failure)?.error?.asMessageError()

    private suspend fun read(chatId: Int, request: Request): LoadResult<Unit> = network.forChat(chatId).withLock {
        val thread = local.thread(chatId)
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
                val current = local.thread(chatId)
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
    ) {
        val firstPage = request is Request.Refresh && thread.lastSyncMillis == null
        if (request is Request.Refresh && !firstPage) {
            request.hasMore = page.messages.size == UPDATE_LIMIT &&
                    page.messages.any { it.sequence > thread.afterCursor }
        }
        val updated = thread.copy(
            generation = page.generation ?: thread.generation,
            beforeCursor = if (firstPage || request == Request.Older) page.nextCursor else thread.beforeCursor,
            afterCursor = if (request is Request.Refresh) {
                maxOf(thread.afterCursor, page.messages.maxOfOrNull { it.sequence } ?: 0L)
            } else thread.afterCursor,
            lastSyncMillis = if (request is Request.Refresh) clock.millis() else thread.lastSyncMillis
        )
        local.save(
            thread = updated,
            page = page,
            replace = replace,
            search = request is Request.Search,
            title = (request as? Request.Refresh)?.title?.takeUnless { firstPage },
            previousSequence = thread.afterCursor
        )
    }

    private sealed interface Request {
        class Refresh(val title: String?) : Request {
            var hasMore = false
        }
        data object Older : Request
        data class Search(val query: String) : Request
    }
}

private fun NetworkError.asMessageError(): MessageError = when (this) {
    NetworkError.Connection -> MessageError.Connection
    NetworkError.Timeout -> MessageError.Timeout
    NetworkError.InvalidData -> MessageError.InvalidData
    NetworkError.Unauthorized -> MessageError.Unauthorized
    NetworkError.NotFound -> MessageError.NotFound
    NetworkError.Unavailable -> MessageError.Unavailable
    is NetworkError.RateLimited -> MessageError.RateLimited
    is NetworkError.Conflict -> MessageError.Conflict
}
