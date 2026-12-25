package com.example.messenger.data.server

import com.example.messenger.domain.server.*
import com.example.messenger.server.api.ServerDetailsDto
import com.example.messenger.server.api.ServerErrorDto
import com.example.messenger.server.api.ServerPageDto
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import com.example.messenger.server.api.ServerPatch
import com.example.messenger.server.api.SyncReceipt
import io.ktor.client.request.preparePut
import io.ktor.client.request.setBody
import io.ktor.http.contentType
import io.ktor.client.request.accept
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.utils.io.readRemaining
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Clock
import java.time.DateTimeException
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal class RemoteServerDataSource(
    private val client: HttpClient,
    private val baseUrl: Url,
    private val clock: Clock = Clock.systemUTC(),
    private val retryHttp: Boolean = true,
    private val retryDelay: suspend (Int) -> Unit = { attempt ->
        delay(150L * (1 shl attempt) + Random.nextLong(100))
    }
) {
    suspend fun search(
        query: String,
        sortByName: Boolean,
        cursor: String?
    ): ServerResult<ServerPageDto> = read(url("servers") {
        parameters.append("q", query)
        parameters.append("sort", if (sortByName) "name" else "default")
        parameters.append("limit", "5")
        cursor?.let { parameters.append("cursor", it) }
    })

    suspend fun details(id: Int): ServerResult<ServerDetailsDto> =
        read(url("servers", id.toString()))

    suspend fun send(changes: Map<Int, ServerPatch>): ServerResult<SyncReceipt> =
        read(url("changes"), API_JSON.encodeToString(changes))

    private fun url(vararg path: String, configure: URLBuilder.() -> Unit = {}): Url =
        URLBuilder(baseUrl).apply {
            appendPathSegments(*path)
            configure()
        }.build()

    private suspend inline fun <reified T> read(url: Url, body: String? = null): ServerResult<T> {
        try {
            var attempt = 0
            while (true) {
                val request = if (body == null) client.prepareGet(url) {
                    accept(ContentType.Application.Json)
                } else client.preparePut(url) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
                val result: ServerResult<T>? = request.execute { response ->
                    when {
                        response.status.value in RETRYABLE_STATUSES && retryHttp && attempt < 2 -> null
                        response.status.value == 200 ->
                            ServerResult.Success(API_JSON.decodeFromString<T>(response.bodyAsText()))
                        else -> ServerResult.Failure(mapFailure(response))
                    }
                }
                currentCoroutineContext().ensureActive()
                if (result != null) return result
                retryDelay(attempt++)
            }
        } catch (_: SerializationException) {
            currentCoroutineContext().ensureActive()
            return ServerResult.Failure(ServerFailure.InvalidData)
        } catch (_: HttpRequestTimeoutException) {
            currentCoroutineContext().ensureActive()
            return ServerResult.Failure(ServerFailure.TimedOut)
        } catch (_: SocketTimeoutException) {
            currentCoroutineContext().ensureActive()
            return ServerResult.Failure(ServerFailure.TimedOut)
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            return ServerResult.Failure(ServerFailure.Unavailable)
        }
    }

    private suspend fun mapFailure(response: HttpResponse): ServerFailure {
        val body = response.bodyAsChannel()
        return try {
            when (response.status.value) {
                401, 403 -> ServerFailure.Unauthorized
                404 -> ServerFailure.NotFound
                409 -> {
                    val bytes = body.readRemaining(4097).readByteArray()
                    val code = if (bytes.size <= 4096) {
                        try {
                            API_JSON.decodeFromString<ServerErrorDto>(bytes.decodeToString()).code
                        } catch (_: SerializationException) {
                            null
                        }
                    } else {
                        null
                    }
                    ServerFailure.Conflict(staleCursor = code == "STALE_CURSOR")
                }
                429 -> ServerFailure.RateLimited(retryAt(response.headers[HttpHeaders.RetryAfter]))
                408 -> ServerFailure.TimedOut
                in 400..499 -> ServerFailure.InvalidData
                in 500..599 -> ServerFailure.ServerError
                else -> ServerFailure.Unavailable
            }
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            if (response.status.value == 409) ServerFailure.Conflict(false) else ServerFailure.Unavailable
        } finally {
            body.cancel(null)
        }
    }

    private fun retryAt(header: String?): Instant {
        val now = clock.instant()
        val value = header?.trim()
        return try {
            val seconds = value?.toLongOrNull()
            when {
                seconds != null && seconds >= 0 -> now.plusSeconds(seconds)
                value != null -> maxOf(now, ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
                else -> now.plusSeconds(5)
            }
        } catch (_: DateTimeException) {
            now.plusSeconds(5)
        } catch (_: ArithmeticException) {
            now.plusSeconds(5)
        }
    }
}

private val API_JSON = Json { ignoreUnknownKeys = true }
private val RETRYABLE_STATUSES = setOf(502, 503, 504)

internal fun createServerHttpClient(
    origin: Url,
    token: () -> String?,
    timeoutMillis: Long = 4_000
): HttpClient = HttpClient(OkHttp) {
    followRedirects = false
    engine {
        config { retryOnConnectionFailure(false) }
    }
    install(HttpTimeout) {
        connectTimeoutMillis = minOf(timeoutMillis, 2_000)
        socketTimeoutMillis = timeoutMillis
        requestTimeoutMillis = timeoutMillis
    }
    install(createClientPlugin("ServerAuthorization") {
        onRequest { request, _ ->
            val url = request.url
            if (url.protocol == origin.protocol && url.host == origin.host && url.port == origin.port) {
                token()?.let { request.headers[HttpHeaders.Authorization] = "Bearer $it" }
            }
        }
    })
}
