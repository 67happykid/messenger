package com.example.messenger.backend

import com.example.messenger.server.api.DEMO_SERVER_TOKEN
import com.example.messenger.server.api.ServerErrorDto
import com.example.messenger.server.api.ServerPageDto
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.util.Locale
import com.example.messenger.server.api.ServerPatch
import com.example.messenger.server.api.SyncReceipt
import io.ktor.server.request.receive
import io.ktor.server.routing.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path

fun main() {
    val port = System.getenv("MESSENGER_SERVER_PORT")?.toInt() ?: 8080
    embeddedServer(Netty, host = "127.0.0.1", port = port) {
        serverApi(file = Path.of("lab10-catalog.json"))
    }.start(wait = true)
}

internal fun Application.serverApi(token: String = DEMO_SERVER_TOKEN, file: Path? = null) {
    install(ContentNegotiation) { json() }
    val catalog = ServerCatalog(file)

    routing {
        put("/api/changes") {
            if (!call.authorize(token)) return@put
            val changes = call.receive<Map<Int, ServerPatch>>()
            try {
                withContext(Dispatchers.IO) { catalog.applyChanges(changes) }
                call.respond(SyncReceipt(changes.size))
            } catch (_: IllegalArgumentException) {
                call.respond(HttpStatusCode.BadRequest, ServerErrorDto("INVALID_CHANGES"))
            }
        }

        get("/api/servers") {
            if (!call.authorize(token)) return@get
            val params = call.request.queryParameters
            val query = params["q"].orEmpty().trim()
            val sort = params["sort"] ?: "default"
            val limit = (params["limit"] ?: "5").toIntOrNull()
            val offset = (params["cursor"] ?: "0").toIntOrNull()

            if (sort !in listOf("default", "name") || limit == null || limit !in 1..50 ||
                offset == null || offset < 0
            ) {
                call.respond(HttpStatusCode.BadRequest, ServerErrorDto("INVALID_PAGE"))
                return@get
            }

            val matches = catalog.servers.map { it.server }.filter { it.name.contains(query, ignoreCase = true) }
            val ordered = if (sort == "name") {
                matches.sortedWith(compareBy({ it.name.lowercase(Locale.ROOT) }, { it.id }))
            } else {
                matches
            }

            if (offset > ordered.size) {
                call.respond(HttpStatusCode.Conflict, ServerErrorDto("STALE_CURSOR"))
                return@get
            }
            val items = ordered.drop(offset).take(limit)
            val end = offset + items.size
            call.respond(ServerPageDto(items, end.takeIf { it < ordered.size }?.toString()))
        }

        get("/api/servers/{id}") {
            if (!call.authorize(token)) return@get
            val server = catalog.servers.find { it.server.id == call.parameters["id"]?.toIntOrNull() }
            if (server == null) {
                call.respond(HttpStatusCode.NotFound, ServerErrorDto("SERVER_NOT_FOUND"))
            } else {
                call.respond(server)
            }
        }
    }
}

private suspend fun ApplicationCall.authorize(token: String): Boolean {
    if (request.headers[HttpHeaders.Authorization] == "Bearer $token") return true
    response.header(HttpHeaders.WWWAuthenticate, "Bearer")
    respond(HttpStatusCode.Unauthorized, ServerErrorDto("UNAUTHORIZED"))
    return false
}
