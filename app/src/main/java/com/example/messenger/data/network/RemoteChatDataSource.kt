package com.example.messenger.data.network

import com.example.messenger.data.network.dto.ApiErrorDto
import com.example.messenger.data.network.dto.ChatPageDto
import com.example.messenger.domain.ChatPage
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Clock
import java.time.DateTimeException
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import retrofit2.Response
import kotlin.random.Random

class RemoteChatDataSource(
    private val api: ChatApi,
    private val clock: Clock = Clock.systemUTC(),
    private val totalTimeoutMillis: Long = 25_000L
) {

    suspend fun search(
        query: String,
        favoriteIds: Set<Int>? = null,
        cursor: String? = null,
        limit: Int = 20
    ): LoadResult<ChatPage> {
        return try {
            withTimeoutOrNull(totalTimeoutMillis) {
                val response = requestWithRetry(
                    query = query,
                    favoriteIds = favoriteIds,
                    cursor = cursor,
                    limit = limit
                )

                currentCoroutineContext().ensureActive()

                if (response.isSuccessful) {
                    val body = response.body()

                    if (body == null) {
                        LoadResult.Failure(NetworkError.InvalidData)
                    } else {
                        LoadResult.Success(body.toDomain())
                    }
                } else {
                    LoadResult.Failure(
                        mapHttpError(response)
                    )
                }
            } ?: LoadResult.Failure(NetworkError.Timeout)
        } catch (exception: Exception) {
            currentCoroutineContext().ensureActive()

            val error = when (exception) {
                is CancellationException -> throw exception

                is InterruptedIOException ->
                    NetworkError.Timeout

                is IOException ->
                    NetworkError.Connection

                is SerializationException,
                is InvalidPayloadException ->
                    NetworkError.InvalidData

                else -> throw exception
            }

            LoadResult.Failure(error)
        }
    }

    private suspend fun requestWithRetry(
        query: String,
        favoriteIds: Set<Int>?,
        cursor: String?,
        limit: Int
    ): Response<ChatPageDto> {
        var retries = 0

        while (true) {
            currentCoroutineContext().ensureActive()

            val response = api.searchChats(
                query = query,
                favoriteIds = favoriteIds
                    ?.sorted()
                    ?.joinToString(","),
                cursor = cursor,
                limit = limit
            )

            val canRetry =
                response.code() in setOf(502, 503, 504) &&
                        retries < 2

            if (!canRetry) {
                return response
            }

            response.errorBody()?.close()

            val backoffMillis = 250L shl retries
            retries += 1

            delay(
                backoffMillis + Random.nextLong(100)
            )
        }
    }

    internal suspend fun mapHttpError(
        response: Response<*>
    ): NetworkError {
        val errorCode = readErrorCode(response)

        return when (response.code()) {
            401 -> NetworkError.Unauthorized

            404 -> NetworkError.NotFound

            409 -> NetworkError.Conflict(
                reloadAllowed = errorCode in setOf("VERSION_CONFLICT", "HISTORY_RESET")
            )

            429 -> NetworkError.RateLimited(
                retryAfterMillis = parseRetryAfter(
                    response.headers()["Retry-After"]
                )
            )

            else -> NetworkError.Unavailable
        }
    }

    private suspend fun readErrorCode(
        response: Response<*>
    ): String? = withContext(Dispatchers.IO) {
        try {
            response.errorBody()?.use { body ->
                val source = body.source()

                source.request(MAX_ERROR_BODY_BYTES + 1)

                if (source.buffer.size > MAX_ERROR_BODY_BYTES) {
                    return@use null
                }

                val text = source.readUtf8()

                NetworkClient.json
                    .decodeFromString<ApiErrorDto>(text)
                    .code
            }
        } catch (exception: SerializationException) {
            null
        } catch (exception: IOException) {
            currentCoroutineContext().ensureActive()
            null
        }
    }

    private fun parseRetryAfter(value: String?): Long? {
        val text = value?.trim() ?: return null

        val seconds = text.toLongOrNull()

        if (seconds != null) {
            if (seconds < 0) return null

            return seconds
                .coerceAtMost(Long.MAX_VALUE / 1000)
                .times(1000)
        }

        return try {
            val retryAt = ZonedDateTime.parse(
                text,
                DateTimeFormatter.RFC_1123_DATE_TIME
            ).toInstant()

            Duration.between(
                clock.instant(),
                retryAt
            ).toMillis().coerceAtLeast(0)
        } catch (exception: DateTimeException) {
            null
        } catch (exception: ArithmeticException) {
            null
        }
    }

    companion object {
        private const val MAX_ERROR_BODY_BYTES = 8192L
    }
}