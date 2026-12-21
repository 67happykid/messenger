package com.example.messenger.backend

import com.example.messenger.server.api.DEMO_SERVER_TOKEN
import com.example.messenger.server.api.ServerDetailsDto
import com.example.messenger.server.api.ServerPageDto
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ServerApiTest {
    @Test
    fun searchesSortsAndPaginatesTheCatalog() = testApplication {
        application { serverApi() }
        val firstResponse = client.get("/api/servers?q=COMMUNITY&sort=name&limit=5") {
            bearerAuth(DEMO_SERVER_TOKEN)
        }
        assertEquals(HttpStatusCode.OK, firstResponse.status)
        val first = Json.decodeFromString<ServerPageDto>(firstResponse.bodyAsText())
        val secondResponse = client.get("/api/servers?q=COMMUNITY&sort=name&limit=5&cursor=${first.nextCursor}") {
            bearerAuth(DEMO_SERVER_TOKEN)
        }
        val second = Json.decodeFromString<ServerPageDto>(secondResponse.bodyAsText())
        assertEquals(listOf(1, 10, 11, 12, 13), first.items.map { it.id })
        assertEquals(listOf(14, 2, 3, 4, 5), second.items.map { it.id })
        val empty = client.get("/api/servers?q=absent") { bearerAuth(DEMO_SERVER_TOKEN) }
        assertTrue(Json.decodeFromString<ServerPageDto>(empty.bodyAsText()).items.isEmpty())
    }

    @Test
    fun requiresAuthorizationAndReturnsDetailsOrNotFound() = testApplication {
        application { serverApi() }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/servers").status)
        val response = client.get("/api/servers/2") { bearerAuth(DEMO_SERVER_TOKEN) }
        assertEquals(HttpStatusCode.OK, response.status)
        val details = Json.decodeFromString<ServerDetailsDto>(response.bodyAsText())
        assertEquals(2, details.server.id)
        assertEquals(8, details.channels.size)
        assertEquals(28, details.members.size)
        assertEquals("ADMIN", details.members.first().role)

        val notFound = client.get("/api/servers/99") { bearerAuth(DEMO_SERVER_TOKEN) }
        assertEquals(HttpStatusCode.NotFound, notFound.status)
        val stale = client.get("/api/servers?cursor=300") { bearerAuth(DEMO_SERVER_TOKEN) }
        assertEquals(HttpStatusCode.Conflict, stale.status)
    }
}
