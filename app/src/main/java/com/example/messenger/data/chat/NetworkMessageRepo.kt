package com.example.messenger.data.chat

import com.example.messenger.data.network.ChatApi
import com.example.messenger.data.network.MessageRemoteDataSource
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.data.network.dto.MessageDto
import com.example.messenger.data.network.dto.SendMessageDto
import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.Response

internal const val UPDATE_LIMIT = 100

data class RemoteMessage(val sequence: Long, val message: ChatMessage)
data class RemoteMessagePage(val messages: List<RemoteMessage>, val nextCursor: Long?, val generation: String? = null)
data class QueuedMessage(val chatId: Int, val message: ChatMessage, val error: NetworkError? = null)

class NetworkMessageRepo(
    private val api: ChatApi,
    private val remote: RemoteChatDataSource,
    scope: CoroutineScope,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    startMemoryOutbox: Boolean = true
) : MessageRemoteDataSource {
    private val queue = MutableStateFlow<List<QueuedMessage>>(emptyList())
    val outbox = queue.asStateFlow()
    private val delivered = MutableStateFlow<Map<Int, List<RemoteMessage>>>(emptyMap())
    val acknowledgements = delivered.asStateFlow()
    private val retryAt = AtomicLong(Long.MIN_VALUE)

    init {
        if (startMemoryOutbox) scope.launch {
            while (true) {
                for (entry in queue.value) {
                    if (entry.error == null) deliver(entry)
                }
                delay(3_000)
            }
        }
    }

    fun enqueue(chatId: Int, message: ChatMessage) {
        queue.update { it + QueuedMessage(chatId, message) }
    }

    fun retry(messageId: String) {
        queue.update { entries ->
            entries.map { if (it.message.id == messageId) it.copy(error = null) else it }
        }
    }

    override suspend fun load(
        chatId: Int,
        before: Long?,
        after: Long?,
        query: String?,
        generation: String?
    ): LoadResult<RemoteMessagePage> = request {
        api.getMessages(chatId, before, after, query, if (after == null) 20 else UPDATE_LIMIT, generation)
    }.let { result ->
        when (result) {
            is LoadResult.Failure -> result
            is LoadResult.Success -> LoadResult.Success(
                RemoteMessagePage(result.value.items.map { it.toDomain() }, result.value.nextCursor, result.value.generation)
            )
        }
    }

    override suspend fun sendNow(
        chatId: Int,
        message: ChatMessage,
        onUncertain: () -> Unit
    ): LoadResult<RemoteMessage> =
        when (val result = request(onUncertain) { api.sendMessage(chatId, SendMessageDto(message.id, message.text)) }) {
            is LoadResult.Success -> LoadResult.Success(result.value.toDomain())
            is LoadResult.Failure -> result
        }

    private suspend fun deliver(entry: QueuedMessage) {
        val message = entry.message
        when (val result = sendNow(entry.chatId, message)) {
            is LoadResult.Success -> {
                val confirmed = result.value
                delivered.update { it + (entry.chatId to (it[entry.chatId].orEmpty() + confirmed)) }
                queue.update { entries -> entries.filterNot { it.message.id == message.id } }
            }
            is LoadResult.Failure -> when (result.error) {
                NetworkError.Connection, NetworkError.Timeout, NetworkError.Unavailable,
                is NetworkError.RateLimited -> Unit
                else -> queue.update { entries ->
                    entries.map { if (it.message.id == message.id) it.copy(error = result.error) else it }
                }
            }
        }
    }

    private suspend fun <T> request(
        onUncertain: () -> Unit = {},
        call: suspend () -> Response<T>
    ): LoadResult<T> {
        val now = nowMillis()
        val deadline = retryAt.get()
        if (deadline > now) return LoadResult.Failure(NetworkError.RateLimited(deadline - now))
        return try {
            val response = call()
            if (response.isSuccessful) {
                response.body()?.let { LoadResult.Success(it) } ?: run {
                    onUncertain()
                    LoadResult.Failure(NetworkError.InvalidData)
                }
            } else {
                if (response.code() >= 500 || response.code() == 408) onUncertain()
                val error = when (response.code()) {
                    401, 404, 409, 429 -> remote.mapHttpError(response)
                    in 400..499 -> {
                        response.errorBody()?.close()
                        if (response.code() == 408) NetworkError.Timeout else NetworkError.InvalidData
                    }
                    else -> remote.mapHttpError(response)
                }
                if (error is NetworkError.RateLimited) {
                    val receivedAt = nowMillis()
                    val delay = error.retryAfterMillis ?: 3_000
                    val deadlineAfterResponse = if (receivedAt > Long.MAX_VALUE - delay) Long.MAX_VALUE else receivedAt + delay
                    retryAt.accumulateAndGet(deadlineAfterResponse, ::maxOf)
                }
                LoadResult.Failure(error)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: java.net.ConnectException) {
            LoadResult.Failure(NetworkError.Connection)
        } catch (_: java.net.UnknownHostException) {
            LoadResult.Failure(NetworkError.Connection)
        } catch (_: java.io.InterruptedIOException) {
            onUncertain()
            LoadResult.Failure(NetworkError.Timeout)
        } catch (_: java.io.IOException) {
            onUncertain()
            LoadResult.Failure(NetworkError.Connection)
        } catch (_: kotlinx.serialization.SerializationException) {
            onUncertain()
            LoadResult.Failure(NetworkError.InvalidData)
        }
    }
}

private fun MessageDto.toDomain() = RemoteMessage(
    sequence,
    ChatMessage(id = id, text = text, isFromMe = isFromMe, timestamp = timestamp)
)
