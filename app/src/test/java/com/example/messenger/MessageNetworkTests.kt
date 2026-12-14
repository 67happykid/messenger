package com.example.messenger

import com.example.messenger.data.chat.NetworkMessageRepo
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.data.repository.ChatMessage
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

class MessageNetworkTests {
    @get:Rule val timeout: Timeout = Timeout.seconds(25)

    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope
    private lateinit var tokens: MemoryTokenProvider
    private lateinit var repo: NetworkMessageRepo
    private val now = AtomicLong(1000)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        tokens = MemoryTokenProvider("demo-token")
        val api = NetworkClient.createChatApi(server.url("/api/").toString(), tokens)
        repo = NetworkMessageRepo(api, RemoteChatDataSource(api), scope, now::get)
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    @Test
    fun historyPreservesChatIdCursorAndMessageFields() = runBlocking {
        respond(body = page(message(11), cursor = 11))
        val first = success(repo.load(7))
        assertEquals(11L, first.nextCursor)
        assertEquals(ChatMessage("m11", "Сообщение 11", true, 11000), first.messages.single().message)
        val firstRequest = take()
        assertEquals("GET", firstRequest.method)
        assertEquals("/api/chats/7/messages", firstRequest.url.encodedPath)
        assertEquals("20", firstRequest.url.queryParameter("limit"))
        assertNull(firstRequest.url.queryParameter("before"))
        assertEquals("Bearer demo-token", firstRequest.headers["Authorization"])

        respond(body = page(message(10, fromMe = false)))
        val older = success(repo.load(7, before = first.nextCursor))
        assertEquals(10L, older.messages.single().sequence)
        assertFalse(older.messages.single().message.isFromMe)
        assertNull(older.nextCursor)
        assertEquals("11", take().url.queryParameter("before"))
    }

    @Test
    fun pollingRequestsOnlyNewMessagesAndAcceptsEmptyPage() = runBlocking {
        respond(body = page())
        val result = success(repo.load(7, after = 21))
        assertTrue(result.messages.isEmpty())
        val request = take()
        assertEquals("21", request.url.queryParameter("after"))
        assertEquals("100", request.url.queryParameter("limit"))
        assertNull(request.url.queryParameter("before"))
    }

    @Test
    fun searchEncodesQueryAndUsesCurrentToken() = runBlocking {
        tokens.update("demo-peer-token")
        respond(body = page(message(2, fromMe = false)))
        assertEquals("m2", success(repo.load(7, query = "Привет & мир")).messages.single().message.id)
        val request = take()
        assertEquals("Привет & мир", request.url.queryParameter("q"))
        assertEquals("Bearer demo-peer-token", request.headers["Authorization"])
    }

    @Test
    fun httpErrorsMapToDomainErrors() = runBlocking {
        val cases = listOf(
            Triple(401, "", NetworkError.Unauthorized),
            Triple(404, "", NetworkError.NotFound),
            Triple(409, """{"code":"VERSION_CONFLICT"}""", NetworkError.Conflict(true)),
            Triple(409, "malformed error body", NetworkError.Conflict(false)),
            Triple(409, """{"code":"VERSION_CONFLICT","padding":"${"x".repeat(100_000)}"}""", NetworkError.Conflict(false)),
            Triple(500, "", NetworkError.Unavailable),
            Triple(503, "", NetworkError.Unavailable),
            Triple(418, "", NetworkError.Unavailable)
        )
        for ((status, body, expected) in cases) {
            respond(status, body)
            assertEquals("HTTP $status", expected, failure(repo.load(7)))
        }
    }

    @Test
    fun malformedIncompleteAndMissingSuccessBodiesAreInvalidData() = runBlocking {
        for (body in listOf("not json", """{"items":[{"id":"m1"}]}""", "")) {
            respond(body = body)
            assertEquals(NetworkError.InvalidData, failure(repo.load(7)))
        }
        respond(status = 204)
        assertEquals(NetworkError.InvalidData, failure(repo.load(7)))
    }

    @Test
    fun rateLimitBlocksNetworkCallsUntilRetryAfterExpires() = runBlocking {
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "2").build())
        assertEquals(NetworkError.RateLimited(2000), failure(repo.load(7)))
        now.addAndGet(1000)
        assertEquals(NetworkError.RateLimited(1000), failure(repo.load(7)))
        assertEquals(1, server.requestCount)
        now.addAndGet(1000)
        respond(body = page())
        assertTrue(success(repo.load(7)).messages.isEmpty())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun unexpectedEndOfStreamAllowsNextRequest() = runBlocking {
        disconnect()
        assertEquals(NetworkError.Connection, failure(repo.load(7)))
        respond(body = page())
        assertTrue(success(repo.load(7)).messages.isEmpty())
    }

    @Test
    fun stalledResponseBecomesTimeout() = runBlocking {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())
        assertEquals(NetworkError.Timeout, failure(repo.load(7)))
    }

    @Test
    fun cancellationIsPropagatedAndAnotherRequestCanComplete() = runBlocking {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())
        val pending = async { repo.load(7) }
        kotlinx.coroutines.yield()
        take()
        pending.cancel()
        try {
            pending.await()
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // Expected.
        }
        respond(body = page())
        assertTrue(success(repo.load(7)).messages.isEmpty())
    }

    @Test
    fun sendRetriesAfterConnectionLossWithSameClientIdAndAcknowledgesOnce() = runBlocking {
        disconnect()
        val sent = ChatMessage(id = "client-123", text = "Офлайн")
        repo.enqueue(7, sent)
        respond(body = message(31, id = sent.id, text = sent.text))

        val confirmed = withTimeout(12_000) {
            repo.acknowledgements.first { it[7]?.isNotEmpty() == true }.getValue(7)
        }
        withTimeout(2_000) { repo.outbox.first { it.isEmpty() } }
        assertEquals(listOf(sent.id), confirmed.map { it.message.id })
        assertEquals(31L, confirmed.single().sequence)
        repeat(2) {
            val request = take()
            assertEquals("POST", request.method)
            assertEquals("/api/chats/7/messages", request.url.encodedPath)
            val payload = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
            assertEquals(sent.id, payload.getValue("client_id").jsonPrimitive.content)
            assertEquals(sent.text, payload.getValue("text").jsonPrimitive.content)
        }
    }

    @Test
    fun unauthorizedSendStaysInOutboxUntilRequestedAgain() = runBlocking {
        respond(status = 401)
        val sent = ChatMessage(id = "requires-auth", text = "Сообщение")
        repo.enqueue(7, sent)
        val failed = withTimeout(8_000) {
            repo.outbox.first { it.singleOrNull()?.error != null }.single()
        }
        assertEquals(NetworkError.Unauthorized, failed.error)
        assertTrue(repo.acknowledgements.value.isEmpty())
        tokens.update("restored-token")
        respond(status = 201, body = message(31, id = sent.id, text = sent.text))
        repo.retry(sent.id)
        withTimeout(8_000) { repo.outbox.first { it.isEmpty() } }
        assertEquals("Bearer demo-token", take().headers["Authorization"])
        assertEquals("Bearer restored-token", take().headers["Authorization"])
        assertEquals(sent.id, repo.acknowledgements.value.getValue(7).single().message.id)
    }

    private fun respond(status: Int = 200, body: String = "") {
        server.enqueue(MockResponse.Builder().code(status)
            .addHeader("Content-Type", "application/json").body(body).build())
    }

    private fun disconnect() {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build())
    }

    private fun take(): RecordedRequest =
        requireNotNull(server.takeRequest(6, TimeUnit.SECONDS)) { "No HTTP request recorded" }

    private fun page(vararg messages: String, cursor: Long? = null) =
        """{"items":[${messages.joinToString(",")}],"next_cursor":${cursor ?: "null"}}"""

    private fun message(sequence: Long, id: String = "m$sequence", text: String = "Сообщение $sequence", fromMe: Boolean = true) =
        """{"id":"$id","sequence":$sequence,"text":"$text","timestamp":${sequence * 1000},"is_from_me":$fromMe}"""

    private fun <T> success(result: LoadResult<T>): T = (result as LoadResult.Success).value

    private fun failure(result: LoadResult<*>): NetworkError = (result as LoadResult.Failure).error
}
