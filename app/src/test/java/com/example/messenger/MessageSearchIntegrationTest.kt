package com.example.messenger

import com.example.messenger.data.chat.NetworkMessageRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MessageSearchIntegrationTest {
    private val page = """
        {
          "items": [
            {"id":"old","sequence":3,"text":"План встречи","timestamp":10,"is_from_me":false}
          ],
          "next_cursor":null,
          "generation":"history-1"
        }
    """.trimIndent()

    private fun withServer(block: suspend TestScope.(MockWebServer, NetworkMessageRepo) -> Unit) = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = NetworkClient.createChatApi(
                server.url("/api/").toString(),
                MemoryTokenProvider("test-token")
            )
            val repo = NetworkMessageRepo(
                api, RemoteChatDataSource(api), backgroundScope,
                nowMillis = { testScheduler.currentTime },
                startMemoryOutbox = false
            )
            block(server, repo)
        }
    }

    private fun MockWebServer.reply(body: String, code: Int = 200) {
        enqueue(MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build())
    }

    @Test
    fun searchUsesCorrectDialogAndDecodesFoundMessage() = withServer { server, repo ->
        server.reply(page)
        val query = "План & время + место?"
        val result = repo.load(7, query = query, generation = "history-1")
        val response = (result as LoadResult.Success).value
        val match = response.messages.single()
        assertEquals(3L, match.sequence)
        assertEquals("old", match.message.id)
        assertEquals("План встречи", match.message.text)
        assertEquals(10L, match.message.timestamp)
        assertFalse(match.message.isFromMe)
        assertEquals("history-1", response.generation)
        assertNull(response.nextCursor)

        val request = requireNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        assertEquals("GET", request.method)
        assertEquals("/api/chats/7/messages", request.url.encodedPath)
        assertEquals(query, request.url.queryParameter("q"))
        assertEquals("history-1", request.url.queryParameter("generation"))
        assertNull(request.url.queryParameter("before"))
        assertNull(request.url.queryParameter("after"))
        assertEquals("Bearer test-token", request.headers["Authorization"])
    }

    @Test
    fun timeoutThenRetryReturnsResults() = withServer { server, repo ->
        server.reply("{}", 408)
        server.reply(page)
        val error = repo.load(7, query = "План")
        assertEquals(LoadResult.Failure(NetworkError.Timeout), error)
        val retry = repo.load(7, query = "План") as LoadResult.Success
        assertEquals("План встречи", retry.value.messages.single().message.text)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rateLimitPreventsEarlyRetryAndAllowsEmptyResultAtDeadline() = withServer { server, repo ->
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "2").body("{}").build())
        server.reply("""{"items":[]}""")
        assertEquals(LoadResult.Failure(NetworkError.RateLimited(2000)), repo.load(7, query = "План"))
        advanceTimeBy(1999)
        assertEquals(LoadResult.Failure(NetworkError.RateLimited(1)), repo.load(7, query = "План"))
        assertEquals(1, server.requestCount)
        advanceTimeBy(1)
        val retry = repo.load(7, query = "План") as LoadResult.Success
        assertTrue(retry.value.messages.isEmpty())
        assertEquals(2, server.requestCount)
    }
}
