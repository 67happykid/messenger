package com.example.messenger.data.chat

import com.example.messenger.di.MessageScope
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import androidx.room.withTransaction
import androidx.work.ExistingWorkPolicy
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineStart
import com.example.messenger.background.MessageSyncScheduler
import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.local.mapper.toDomain
import com.example.messenger.data.local.mapper.toEntity
import com.example.messenger.data.network.MessageRemoteDataSource
import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MessageLocks {
    private val locks = ConcurrentHashMap<Int, Mutex>()
    fun forChat(chatId: Int): Mutex = locks.computeIfAbsent(chatId) { Mutex() }
}

@Singleton
class MessageOutbox @Inject constructor(
    private val database: MessengerDatabase,
    private val remote: MessageRemoteDataSource,
    private val scheduler: MessageSyncScheduler,
    @MessageScope private val scope: CoroutineScope,
    private val clock: Clock,
    private val network: MessageLocks
) {
    private val dao = database.messageDao()

    private val changes = MessageLocks()

    suspend fun restoreQueue() {
        for (chatId in dao.pendingChats()) restoreChat(chatId)
    }

    suspend fun restoreChat(chatId: Int) = changes.forChat(chatId).withLock {
        if (dao.head(chatId) != null) scheduler.send(chatId, ExistingWorkPolicy.KEEP)
    }

    fun enqueue(chatId: Int, message: ChatMessage) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { queue(chatId, message) }
    }

    suspend fun queue(chatId: Int, message: ChatMessage) = changes.forChat(chatId).withLock {
        val last = database.withTransaction {
            dao.ensureThread(MessageThreadEntity(chatId))
            val tail = dao.lastQueuedTime(chatId)
            if (dao.message(chatId, message.id) == null) {
                val timestamp = maxOf(message.timestamp, (tail ?: 0L) + 1)
                dao.upsertMessages(listOf(MessageEntity(
                    chatId, message.id, null, message.text, true, timestamp, "pending", true
                )))
            }
            tail
        }
        schedule(chatId, wasEmpty = last == null)
    }

    private suspend fun schedule(chatId: Int, wasEmpty: Boolean) {
        val policy = if (wasEmpty) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
        scheduler.send(chatId, policy)
    }

    suspend fun cancel(chatId: Int, id: String) = changes.forChat(chatId).withLock {
        val head = dao.head(chatId)
        if (dao.cancel(chatId, id) == 1 && head?.id == id) {
            if (dao.head(chatId) == null) scheduler.cancel(chatId)
            else scheduler.send(chatId, ExistingWorkPolicy.REPLACE)
        }
    }

    suspend fun retry(chatId: Int, id: String) = changes.forChat(chatId).withLock {
        val tail = dao.lastQueuedTime(chatId)
        val timestamp = maxOf(clock.millis(), (tail ?: 0L) + 1)
        if (dao.retry(chatId, id, timestamp) == 1) schedule(chatId, wasEmpty = tail == null)
    }

    private enum class Step { EMPTY, NEXT, RETRY, RESET_BACKOFF }

    suspend fun drain(chatId: Int): Boolean {
        while (true) {
            val step = network.forChat(chatId).withLock { deliverHead(chatId) }
            when (step) {
                Step.EMPTY -> return true
                Step.NEXT -> continue
                Step.RETRY -> return false
                Step.RESET_BACKOFF -> {
                    changes.forChat(chatId).withLock {
                        if (dao.head(chatId) != null) scheduler.send(chatId, ExistingWorkPolicy.APPEND_OR_REPLACE)
                    }
                    return true
                }
            }
        }
    }

    private suspend fun deliverHead(chatId: Int): Step {
        val entry = changes.forChat(chatId).withLock {
            database.withTransaction {
                val row = dao.head(chatId) ?: return@withTransaction null
                if (row.retryAfter > clock.millis()) return@withTransaction row
                if (row.attemptCount >= MAX_ATTEMPTS) {
                    val failed = row.copy(status = "failed", failureReason = "limit",
                        uncertain = row.uncertain || row.status == "sending")
                    dao.upsertMessages(listOf(failed))
                    return@withTransaction failed
                }
                val claimed = row.copy(
                    status = "sending",
                    uncertain = row.uncertain || row.status == "sending",
                    attemptCount = row.attemptCount + 1
                )
                dao.upsertMessages(listOf(claimed))
                claimed
            }
        } ?: return Step.EMPTY
        if (entry.status == "pending") return Step.RETRY
        if (entry.status == "failed") return Step.RESET_BACKOFF
        val next = if (entry.attemptCount > 1) Step.RESET_BACKOFF else Step.NEXT
        val id = entry.id
        var uncertain = entry.uncertain
        return try {
            when (val result = remote.sendNow(chatId, entry.toDomain()) { uncertain = true }) {
                is LoadResult.Success -> {
                    dao.upsertMessages(listOf(result.value.toEntity(chatId, inHistory = true)))
                    next
                }
                is LoadResult.Failure -> {
                    val error = result.error
                    val retry = error.isTemporary() && entry.attemptCount < MAX_ATTEMPTS
                    val wait = (error as? NetworkError.RateLimited)?.retryAfterMillis ?: 0L
                    val now = clock.millis()
                    dao.upsertMessages(listOf(entry.copy(
                        status = if (retry) "pending" else "failed",
                        failureReason = if (error == NetworkError.Unauthorized) "authorization" else "request",
                        uncertain = uncertain,
                        retryAfter = now + wait.coerceIn(0L, Long.MAX_VALUE - now)
                    )))
                    if (retry) Step.RETRY else next
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                if (dao.message(chatId, id)?.status == "sending") {
                    dao.upsertMessages(listOf(entry.copy(status = "pending", uncertain = true)))
                }
            }
            throw cancelled
        }
    }
}

internal const val MAX_ATTEMPTS = 5

internal fun NetworkError.isTemporary() = this == NetworkError.Connection ||
        this == NetworkError.Timeout || this == NetworkError.Unavailable || this is NetworkError.RateLimited
