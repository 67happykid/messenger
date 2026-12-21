package com.example.messenger

import com.example.messenger.data.chat.MemoryChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

class FavoriteChatsIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: NetworkChatRepo
    private lateinit var localSource: MemoryChatLocalSource

    private val clock = Clock.fixed(
        Instant.parse("2026-12-01T12:00:00Z"),
        ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        val api = NetworkClient.createChatApi(
            baseUrl = server.url("/api/").toString(),
            tokenProvider = MemoryTokenProvider("test-token"),
            enableLogging = false
        )

        val remote = RemoteChatDataSource(
            api = api,
            clock = clock,
            totalTimeoutMillis = 5000
        )

        localSource = MemoryChatLocalSource()

        repository = NetworkChatRepo(
            remote = remote,
            local = localSource,
            clock = clock,
            pageSize = 2
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun enqueueResponse(
        code: Int = 200,
        body: String = successResponse
    ) {
        server.enqueue(
            MockResponse.Builder()
                .code(code)
                .addHeader("Content-Type", "application/json")
                .body(body)
                .build()
        )
    }

    private suspend fun refresh(
        params: ChatSearchParams
    ): LoadResult<Unit> = withContext(Dispatchers.IO) {
        repository.refresh(params)
    }

    @Test
    fun favoriteChatsAreLoadedAndCached() = runTest {
        enqueueResponse()

        val params = ChatSearchParams(
            query = "иван",
            favoriteIds = setOf(1, 6)
        )

        val result = refresh(params)

        assertTrue(result is LoadResult.Success)

        val snapshot = requireNotNull(
            repository.observe(params).first()
        )

        assertEquals(1, snapshot.items.size)
        assertEquals("Иван", snapshot.items.first().title)
        assertEquals(1, snapshot.items.first().id)
        assertEquals(clock.millis(), snapshot.lastRefreshAtMillis)
    }

    @Test
    fun favoriteFilterIsSentCorrectly() = runTest {
        enqueueResponse()

        val params = ChatSearchParams(
            query = "  ИВАН  ",
            favoriteIds = setOf(6, 1)
        )

        assertTrue(refresh(params) is LoadResult.Success)

        val request = requireNotNull(
            server.takeRequest(3, TimeUnit.SECONDS)
        )

        assertEquals("GET", request.method)
        assertEquals("/api/chats", request.url.encodedPath)
        assertEquals("иван", request.url.queryParameter("q"))
        assertEquals(
            "1,6",
            request.url.queryParameter("favorite_ids")
        )
    }

    @Test
    fun disabledFavoritesOmitsFilter() = runTest {
        enqueueResponse()

        val params = ChatSearchParams(
            query = "иван",
            favoriteIds = null
        )

        assertTrue(refresh(params) is LoadResult.Success)

        val request = requireNotNull(
            server.takeRequest(3, TimeUnit.SECONDS)
        )

        assertNull(
            request.url.queryParameter("favorite_ids")
        )
    }

    @Test
    fun emptyFavoritesReturnsEmptyList() = runTest {
        enqueueResponse(
            body = """
                {
                    "items": [],
                    "next_cursor": null
                }
            """.trimIndent()
        )

        val params = ChatSearchParams(
            favoriteIds = emptySet()
        )

        val result = refresh(params)

        assertTrue(result is LoadResult.Success)

        val request = requireNotNull(
            server.takeRequest(3, TimeUnit.SECONDS)
        )

        assertEquals(
            "",
            request.url.queryParameter("favorite_ids")
        )

        val snapshot = requireNotNull(
            repository.observe(params).first()
        )

        assertTrue(snapshot.items.isEmpty())
    }

    @Test
    fun unauthorizedErrorKeepsCachedChats() = runTest {
        val params = ChatSearchParams(
            query = "иван",
            favoriteIds = setOf(1)
        )

        enqueueResponse()

        assertTrue(refresh(params) is LoadResult.Success)

        val before = requireNotNull(
            repository.observe(params).first()
        )

        enqueueResponse(
            code = 401,
            body = "{}"
        )

        val result = refresh(params)

        assertEquals(
            LoadResult.Failure(NetworkError.Unauthorized),
            result
        )

        val after = repository.observe(params).first()

        assertEquals(before, after)
        assertEquals(2, server.requestCount)
    }

    private val successResponse = """
        {
            "items": [
                {
                    "id": 1,
                    "title": "Иван",
                    "last_message": "Ты на лекции?",
                    "peer": {
                        "id": 101,
                        "display_name": "Иван"
                    }
                }
            ],
            "next_cursor": null
        }
    """.trimIndent()
}