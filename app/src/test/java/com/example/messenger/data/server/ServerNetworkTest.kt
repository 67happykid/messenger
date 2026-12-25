package com.example.messenger.data.server

import com.example.messenger.server.api.ServerPatch
import com.example.messenger.ui.server.ChannelType
import com.example.messenger.ui.server.ServerRole
import io.ktor.client.HttpClient
import io.ktor.http.Url
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ServerNetworkTest {
    private lateinit var server: MockWebServer
    private lateinit var client: HttpClient
    private lateinit var api: ServerApi
    private val now = Instant.parse("2026-01-01T10:00:00Z")

    @Before
    fun startServer() {
        server = MockWebServer().apply { start() }
        api = connect()
    }

    @After
    fun stopServer() {
        client.close()
        server.shutdown()
    }

    @Test fun uploadsPendingEditsAndValidatesReceipt() = runBlocking {
        val edits = mapOf(1 to ServerPatch(name = "Study"))
        server.enqueue(json(body = """{"accepted":1}"""))
        assertTrue(api.send(edits) is ServerResult.Success)
        val request = request()
        assertEquals("PUT", request.method)
        assertEquals("/api/changes", request.path)
        assertTrue(request.body.readUtf8().contains("Study"))
        server.enqueue(json(body = """{"accepted":0}"""))
        assertEquals(ServerFailure.InvalidData, api.send(edits).failure())
    }

    @Test fun onlyTemporaryErrorsAreRetried() {
        assertTrue(ServerFailure.ServerError.retryable())
        assertTrue(ServerFailure.TimedOut.retryable())
        assertTrue(ServerFailure.RateLimited(now).retryable())
        assertFalse(ServerFailure.InvalidData.retryable())
        assertFalse(ServerFailure.Unauthorized.retryable())
        assertFalse(ServerFailure.Conflict(false).retryable())
    }

    @Test
    fun sendsSearchContractAndMapsPage() = runBlocking {
        server.enqueue(json(body = page(1, "next")))
        val result = api.search("иванов & ко", true, null).success()
        assertEquals("Community 1", result.items.single().name)
        assertEquals(14, result.items.single().memberCount)
        assertEquals("next", result.nextCursor)

        val request = request()
        val url = checkNotNull(request.requestUrl)
        assertEquals("GET", request.method)
        assertEquals("/api/servers", url.encodedPath)
        assertEquals("иванов & ко", url.queryParameter("q"))
        assertEquals("name", url.queryParameter("sort"))
        assertEquals("5", url.queryParameter("limit"))
        assertNull(url.queryParameter("cursor"))
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
        assertEquals("application/json", request.getHeader("Accept"))
    }

    @Test
    fun mapsChannelsAndMembersFromServerDetails() = runBlocking {
        server.enqueue(json(body = """
            {
              "server":{"id":3,"name":"Community 3","member_count":1},
              "channels":[{"id":300,"name":"general","type":"TEXT","category":"Текстовые"}],
              "members":[{"id":1,"name":"Вы","role":"ADMIN"}]
            }
        """.trimIndent()))
        val details = api.details(3).success()
        assertEquals(listOf("general"), details.channels.map { it.name })
        assertEquals(ChannelType.TEXT, details.channels.single().type)
        assertEquals(ServerRole.ADMIN, details.members.single().role)
        assertEquals("/api/servers/3", request().path)
    }

    @Test
    fun mapsErrorsEvenWhenErrorBodyIsEmptyOrMalformed() = runBlocking {
        val scenarios = listOf(
            Triple(401, "", ServerFailure.Unauthorized),
            Triple(404, "<html>missing</html>", ServerFailure.NotFound),
            Triple(409, """{"code":"STALE_CURSOR"}""", ServerFailure.Conflict(true)),
            Triple(409, "bad body", ServerFailure.Conflict(false)),
            Triple(500, "<html>internal error</html>", ServerFailure.ServerError),
            Triple(418, "", ServerFailure.InvalidData)
        )
        for ((status, body, expected) in scenarios) {
            server.enqueue(json(status, body))
            assertEquals(expected, api.search("", false, null).failure())
        }
        assertEquals(scenarios.size, server.requestCount)
    }

    @Test
    fun mapsRetryAfterSecondsDateAndFallback() = runBlocking {
        val scenarios = listOf(
            "15" to 15L,
            "Thu, 1 Jan 2026 10:00:20 GMT" to 20L,
            "invalid" to 5L,
            null to 5L
        )
        for ((header, seconds) in scenarios) {
            server.enqueue(json(429, "").apply { header?.let { addHeader("Retry-After", it) } })
            assertEquals(
                ServerFailure.RateLimited(now.plusSeconds(seconds)),
                api.search("", false, null).failure()
            )
        }
        assertEquals(scenarios.size, server.requestCount)
    }

    @Test
    fun rejectsMalformedJsonAndInvalidDomainData() = runBlocking {
        for (body in listOf("{", """{"items":[{"id":0,"name":"","member_count":14}]}""")) {
            server.enqueue(json(body = body))
            assertEquals(ServerFailure.InvalidData, api.search("", false, null).failure())
        }
    }

    @Test
    fun timesOutWhenResponseDoesNotArrive() = runBlocking {
        client.close()
        api = connect(timeoutMillis = 250)
        server.enqueue(MockResponse().setHeadersDelay(2, TimeUnit.SECONDS).setBody(page(1)))
        assertEquals(ServerFailure.TimedOut, api.search("", false, null).failure())
    }

    @Test
    fun retriesTemporaryFailuresAndStopsAfterThreeAttempts() = runBlocking {
        server.enqueue(json(503, ""))
        server.enqueue(json(body = page(1)))
        assertEquals(1, api.search("", false, null).success().items.single().id)
        assertEquals(2, server.requestCount)

        repeat(3) { server.enqueue(json(502, "")) }
        assertEquals(ServerFailure.ServerError, api.search("", false, null).failure())
        assertEquals(5, server.requestCount)
    }

    @Test
    fun cancelsAnInProgressRequestWithoutReturningAnError() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        var returned = false
        val job = launch {
            api.search("", false, null)
            returned = true
        }
        withContext(Dispatchers.IO) { request() }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertFalse(returned)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun keepsSendingThePageCursorWhenTheUserRetries() = runBlocking {
        server.enqueue(json(body = page(1, "page two")))
        server.enqueue(json(500, ""))
        server.enqueue(json(body = page(2)))
        val first = api.search("community", true, null).success()
        assertEquals(ServerFailure.ServerError, api.search("community", true, first.nextCursor).failure())
        val next = api.search("community", true, first.nextCursor).success()
        assertEquals(listOf(1, 2), (first.items + next.items).map { it.id })
        assertNull(next.nextCursor)

        assertNull(request().requestUrl?.queryParameter("cursor"))
        repeat(2) {
            val url = checkNotNull(request().requestUrl)
            assertEquals("page two", url.queryParameter("cursor"))
            assertEquals("community", url.queryParameter("q"))
            assertEquals("name", url.queryParameter("sort"))
        }
    }

    @Test
    fun refusesARepeatedCursor() = runBlocking {
        server.enqueue(json(body = page(2, "repeat")))
        assertEquals(ServerFailure.InvalidData, api.search("", false, "repeat").failure())
    }

    private fun connect(timeoutMillis: Long = 4_000): ServerApi {
        val url = Url(server.url("/api/").toString())
        client = createServerHttpClient(url, { "test-token" }, timeoutMillis)
        return ServerApi(
            RemoteServerDataSource(client, url, Clock.fixed(now, ZoneOffset.UTC), retryDelay = {})
        )
    }

    private fun request(): RecordedRequest = checkNotNull(server.takeRequest(3, TimeUnit.SECONDS))

    private fun json(status: Int = 200, body: String) = MockResponse()
        .setResponseCode(status)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun page(id: Int, cursor: String? = null): String {
        val next = if (cursor == null) "null" else "\"$cursor\""
        return """{"items":[{"id":$id,"name":"Community $id","member_count":14}],"next_cursor":$next}"""
    }

    private fun <T> ServerResult<T>.success(): T = (this as ServerResult.Success).value

    private fun ServerResult<*>.failure(): ServerFailure = (this as ServerResult.Failure).error
}
