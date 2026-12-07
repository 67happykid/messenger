package com.example.messenger

import com.example.messenger.data.chat.MemoryChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.network.ChatApi
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatPage
import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

class ChatNetworkTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(20)

    private lateinit var server: MockWebServer
    private lateinit var tokens: MemoryTokenProvider
    private lateinit var api: ChatApi
    private lateinit var remote: RemoteChatDataSource
    private lateinit var repo: NetworkChatRepo

    private val clock = Clock.fixed(
        Instant.parse("2026-12-07T12:00:00Z"),
        ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        tokens = MemoryTokenProvider("test-token")

        api = NetworkClient.createChatApi(
            baseUrl = server.url("/api/").toString(),
            tokenProvider = tokens,
            enableLogging = false
        )

        remote = RemoteChatDataSource(
            api = api,
            clock = clock,
            totalTimeoutMillis = 5000
        )

        repo = NetworkChatRepo(
            remote = remote,
            local = MemoryChatLocalSource(),
            clock = clock,
            pageSize = 2
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun searchSendsCorrectRequestAndMapsResponse() = runBlocking {
        enqueue(
            body = page(
                1,
                nextCursor = "next-page"
            )
        )

        val result = remote.search(
            query = "Иван & друзья",
            favoriteIds = setOf(6, 1),
            cursor = "cursor+/=",
            limit = 2
        )

        val request = takeRequest()

        assertEquals("GET", request.method)
        assertEquals("/api/chats", request.url.encodedPath)
        assertEquals(
            "Иван & друзья",
            request.url.queryParameter("q")
        )
        assertEquals(
            "1,6",
            request.url.queryParameter("favorite_ids")
        )
        assertEquals(
            "cursor+/=",
            request.url.queryParameter("cursor")
        )
        assertEquals("2", request.url.queryParameter("limit"))
        assertEquals(
            "Bearer test-token",
            request.headers["Authorization"]
        )
        assertEquals(
            "application/json",
            request.headers["Accept"]
        )

        val data = successPage(result)
        val chat = data.items.single()

        assertEquals(1, chat.id)
        assertEquals("Chat 1", chat.title)
        assertEquals("Message 1", chat.lastMessage)
        assertEquals(101, chat.peer?.id)
        assertEquals("User 1", chat.peer?.displayName)
        assertEquals("next-page", data.nextCursor)
    }

    @Test
    fun optionalParametersAreOmitted() = runBlocking {
        enqueue()

        remote.search(query = "")

        val request = takeRequest()

        assertNull(request.url.queryParameter("favorite_ids"))
        assertNull(request.url.queryParameter("cursor"))
    }

    @Test
    fun emptyFavoritesAreSentAsEmptyParameter() = runBlocking {
        enqueue()

        remote.search(
            query = "",
            favoriteIds = emptySet()
        )

        assertEquals(
            "",
            takeRequest().url.queryParameter("favorite_ids")
        )
    }

    @Test
    fun missingTokenDoesNotAddAuthorizationHeader() = runBlocking {
        tokens.update(null)
        enqueue()

        remote.search(query = "")

        assertNull(takeRequest().headers["Authorization"])
    }

    @Test
    fun changedTokenIsUsedForNextRequest() = runBlocking {
        enqueue()
        enqueue()

        remote.search(query = "")
        assertEquals(
            "Bearer test-token",
            takeRequest().headers["Authorization"]
        )

        tokens.update("new-token")

        remote.search(query = "")
        assertEquals(
            "Bearer new-token",
            takeRequest().headers["Authorization"]
        )
    }

    @Test
    fun emptySuccessfulResponseIsValidPage() = runBlocking {
        enqueue()

        val result = successPage(
            remote.search(query = "")
        )

        assertTrue(result.items.isEmpty())
        assertNull(result.nextCursor)
    }

    @Test
    fun groupChatCanHaveNoPeer() = runBlocking {
        enqueue(
            body = """
                {
                  "items": [
                    {
                      "id": 5,
                      "title": "Group",
                      "last_message": "Hello",
                      "peer": null
                    }
                  ],
                  "next_cursor": null
                }
            """.trimIndent()
        )

        val result = successPage(
            remote.search(query = "")
        )

        assertEquals(5, result.items.single().id)
        assertNull(result.items.single().peer)
    }

    @Test
    fun unauthorizedResponseMapsToUnauthorized() = runBlocking {
        enqueue(code = 401, body = "")

        assertEquals(
            NetworkError.Unauthorized,
            errorOf(remote.search(query = ""))
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun notFoundResponseMapsToNotFound() = runBlocking {
        enqueue(
            code = 404,
            body = """{"code":"CHAT_NOT_FOUND"}"""
        )

        assertEquals(
            NetworkError.NotFound,
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun versionConflictAllowsReload() = runBlocking {
        enqueue(
            code = 409,
            body = """{"code":"VERSION_CONFLICT"}"""
        )

        assertEquals(
            NetworkError.Conflict(reloadAllowed = true),
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun unknownConflictDoesNotAllowAutomaticResolution() = runBlocking {
        enqueue(
            code = 409,
            body = """{"code":"OTHER_CONFLICT"}"""
        )

        assertEquals(
            NetworkError.Conflict(reloadAllowed = false),
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun rateLimitReadsRetryAfterSeconds() = runBlocking {
        enqueue(
            code = 429,
            body = "",
            retryAfter = "7"
        )

        assertEquals(
            NetworkError.RateLimited(
                retryAfterMillis = 7000
            ),
            errorOf(remote.search(query = ""))
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun rateLimitReadsRetryAfterDate() = runBlocking {
        val retryAt = clock.instant()
            .plusSeconds(7)
            .atZone(ZoneOffset.UTC)
            .format(DateTimeFormatter.RFC_1123_DATE_TIME)

        enqueue(
            code = 429,
            body = "",
            retryAfter = retryAt
        )

        assertEquals(
            NetworkError.RateLimited(
                retryAfterMillis = 7000
            ),
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun invalidRetryAfterDoesNotCrash() = runBlocking {
        enqueue(
            code = 429,
            body = "",
            retryAfter = "not-a-date"
        )

        assertEquals(
            NetworkError.RateLimited(
                retryAfterMillis = null
            ),
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun serverErrorWithHtmlBodyIsHandledSafely() = runBlocking {
        enqueue(
            code = 500,
            body = "<html>Internal server error</html>"
        )

        assertEquals(
            NetworkError.Unavailable,
            errorOf(remote.search(query = ""))
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun unknownStatusMapsToUnavailable() = runBlocking {
        enqueue(
            code = 418,
            body = """{"unexpected":"response"}"""
        )

        assertEquals(
            NetworkError.Unavailable,
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun oversizedErrorBodyDoesNotEnableConflictReload() = runBlocking {
        enqueue(
            code = 409,
            body = """
                {"code":"VERSION_CONFLICT","extra":"${"x".repeat(9000)}"}
            """.trimIndent()
        )

        assertEquals(
            NetworkError.Conflict(reloadAllowed = false),
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun malformedJsonMapsToInvalidData() = runBlocking {
        enqueue(body = "this is not JSON")

        assertEquals(
            NetworkError.InvalidData,
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun missingRequiredFieldsMapToInvalidData() = runBlocking {
        enqueue(
            body = """
                {
                  "items": [{"id": 1}],
                  "next_cursor": null
                }
            """.trimIndent()
        )

        assertEquals(
            NetworkError.InvalidData,
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun invalidDomainDataIsRejected() = runBlocking {
        enqueue(body = page(-1))

        assertEquals(
            NetworkError.InvalidData,
            errorOf(remote.search(query = ""))
        )
    }

    @Test
    fun temporaryErrorIsRetriedAndCanSucceed() = runBlocking {
        enqueue(code = 503, body = "")
        enqueue(body = page(1))

        val result = successPage(
            remote.search(query = "chat")
        )

        assertEquals(listOf(1), result.items.map { it.id })
        assertEquals(2, server.requestCount)

        val firstRequest = takeRequest()
        val retryRequest = takeRequest()

        assertEquals(firstRequest.method, retryRequest.method)
        assertEquals(firstRequest.url, retryRequest.url)
        assertEquals(
            firstRequest.headers["Authorization"],
            retryRequest.headers["Authorization"]
        )
    }

    @Test
    fun retriesStopAfterThreeAttempts() = runBlocking {
        repeat(3) {
            enqueue(code = 503, body = "")
        }

        enqueue(body = page(1))

        assertEquals(
            NetworkError.Unavailable,
            errorOf(remote.search(query = ""))
        )
        assertEquals(3, server.requestCount)
    }

    @Test
    fun stalledRequestEndsWithTimeout() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .onResponseStart(SocketEffect.Stall)
                .build()
        )

        val shortTimeoutRemote = RemoteChatDataSource(
            api = api,
            clock = clock,
            totalTimeoutMillis = 1000
        )

        assertEquals(
            NetworkError.Timeout,
            errorOf(shortTimeoutRemote.search(query = ""))
        )
    }

    @Test
    fun cancellationIsPropagatedAndDoesNotSaveData() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .onResponseStart(SocketEffect.Stall)
                .build()
        )

        val params = ChatSearchParams()
        val cancellationObserved = CompletableDeferred<Boolean>()

        val job = launch(Dispatchers.Default) {
            try {
                repo.refresh(params)
                cancellationObserved.complete(false)
            } catch (exception: CancellationException) {
                cancellationObserved.complete(true)
                throw exception
            }
        }

        try {
            takeRequest()

            job.cancel()

            withTimeout(2000) {
                job.join()
            }

            assertTrue(
                withTimeout(2000) {
                    cancellationObserved.await()
                }
            )

            assertNull(repo.observe(params).first())
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun nextPageUsesCursorAndAppendsChats() = runBlocking {
        val params = ChatSearchParams(
            query = "  ChAt  ",
            favoriteIds = setOf(4, 3, 2, 1)
        )

        enqueue(body = page(1, 2, nextCursor = "page-2"))
        enqueue(body = page(3, 4))

        assertSuccess(repo.refresh(params))
        val firstSnapshot = snapshot(params)

        assertEquals(
            listOf(1, 2),
            firstSnapshot.items.map { it.id }
        )
        assertEquals("page-2", firstSnapshot.nextCursor)
        assertEquals(clock.millis(), firstSnapshot.lastRefreshAtMillis)

        assertSuccess(repo.loadNext(params))

        val finalSnapshot = snapshot(params)

        assertEquals(
            listOf(1, 2, 3, 4),
            finalSnapshot.items.map { it.id }
        )
        assertNull(finalSnapshot.nextCursor)

        val firstRequest = takeRequest()
        val nextRequest = takeRequest()

        assertNull(firstRequest.url.queryParameter("cursor"))
        assertEquals(
            "page-2",
            nextRequest.url.queryParameter("cursor")
        )
        assertEquals("chat", nextRequest.url.queryParameter("q"))
        assertEquals(
            "1,2,3,4",
            nextRequest.url.queryParameter("favorite_ids")
        )
        assertEquals("2", nextRequest.url.queryParameter("limit"))
    }

    @Test
    fun nextPageFailureKeepsExistingChatsAndCursor() = runBlocking {
        val params = ChatSearchParams()

        enqueue(body = page(1, 2, nextCursor = "page-2"))
        assertSuccess(repo.refresh(params))

        val before = snapshot(params)

        enqueue(code = 500, body = "")

        assertEquals(
            NetworkError.Unavailable,
            errorOf(repo.loadNext(params))
        )
        assertEquals(before, snapshot(params))
    }

    @Test
    fun refreshFailureKeepsExistingChats() = runBlocking {
        val params = ChatSearchParams()

        enqueue(body = page(1, 2))
        assertSuccess(repo.refresh(params))

        val before = snapshot(params)

        enqueue(code = 500, body = "")

        assertEquals(
            NetworkError.Unavailable,
            errorOf(repo.refresh(params))
        )
        assertEquals(before, snapshot(params))
    }

    @Test
    fun noRequestIsSentAfterLastPage() = runBlocking {
        val params = ChatSearchParams()

        enqueue(body = page(1))
        assertSuccess(repo.refresh(params))
        assertSuccess(repo.loadNext(params))

        assertEquals(1, server.requestCount)
    }

    @Test
    fun refreshStartsFromFirstPageAgain() = runBlocking {
        val params = ChatSearchParams()

        enqueue(body = page(1, nextCursor = "page-2"))
        enqueue(body = page(2))
        enqueue(body = page(3, nextCursor = "new-page-2"))

        assertSuccess(repo.refresh(params))
        assertSuccess(repo.loadNext(params))
        assertSuccess(repo.refresh(params))

        assertEquals(
            listOf(3),
            snapshot(params).items.map { it.id }
        )
        assertEquals("new-page-2", snapshot(params).nextCursor)

        takeRequest()
        takeRequest()

        assertNull(
            takeRequest().url.queryParameter("cursor")
        )
    }

    @Test
    fun repeatedCursorIsRejectedWithoutChangingCache() = runBlocking {
        val params = ChatSearchParams()

        enqueue(body = page(1, nextCursor = "page-2"))
        assertSuccess(repo.refresh(params))

        val before = snapshot(params)

        enqueue(body = page(2, nextCursor = "page-2"))

        assertEquals(
            NetworkError.InvalidData,
            errorOf(repo.loadNext(params))
        )
        assertEquals(before, snapshot(params))
    }

    private fun enqueue(
        code: Int = 200,
        body: String = page(),
        retryAfter: String? = null
    ) {
        val response = MockResponse.Builder()
            .code(code)
            .addHeader("Content-Type", "application/json")
            .body(body)

        if (retryAfter != null) {
            response.addHeader("Retry-After", retryAfter)
        }

        server.enqueue(response.build())
    }

    private fun page(
        vararg ids: Int,
        nextCursor: String? = null
    ): String {
        val items = ids.joinToString(",") { id ->
            """
                {
                  "id": $id,
                  "title": "Chat $id",
                  "last_message": "Message $id",
                  "peer": {
                    "id": ${100 + id},
                    "display_name": "User $id"
                  },
                  "ignored_field": true
                }
            """.trimIndent()
        }

        val cursor = nextCursor
            ?.let { JsonPrimitive(it).toString() }
            ?: "null"

        return """
            {
              "items": [$items],
              "next_cursor": $cursor
            }
        """.trimIndent()
    }

    private fun takeRequest(): RecordedRequest {
        return requireNotNull(
            server.takeRequest(3, TimeUnit.SECONDS)
        ) {
            "Тестовый сервер не получил запрос"
        }
    }

    private fun successPage(
        result: LoadResult<ChatPage>
    ): ChatPage {
        assertTrue(
            "Ожидался Success, получено: $result",
            result is LoadResult.Success
        )

        return (result as LoadResult.Success).value
    }

    private fun errorOf(
        result: LoadResult<*>
    ): NetworkError {
        assertTrue(
            "Ожидался Failure, получено: $result",
            result is LoadResult.Failure
        )

        return (result as LoadResult.Failure).error
    }

    private fun assertSuccess(
        result: LoadResult<*>
    ) {
        assertFalse(
            "Ожидался Success, получено: $result",
            result is LoadResult.Failure
        )

        assertTrue(result is LoadResult.Success)
    }

    private suspend fun snapshot(
        params: ChatSearchParams
    ): ChatSnapshot {
        return requireNotNull(
            repo.observe(params).first()
        ) {
            "В локальном источнике отсутствуют данные"
        }
    }
}