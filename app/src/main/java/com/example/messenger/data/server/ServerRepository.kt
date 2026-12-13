package com.example.messenger.data.server

import com.example.messenger.ui.server.ServerInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class ServerRepository {
    suspend fun loadServers(): List<ServerInfo> = coroutineScope {
        val catalog = async(Dispatchers.Default) { loadSampleServerCatalog() }
        val serverDetails = async(Dispatchers.Default) { loadSampleServerDetails() }

        val servers = catalog.await()
        val detailsById = serverDetails.await()
        servers.map { server ->
            val details = checkNotNull(detailsById[server.id]) {
                "Missing details for server ${server.id}"
            }
            ServerInfo(
                id = server.id,
                name = server.name,
                avatarUri = server.avatarUri,
                channels = details.channels,
                members = details.members
            )
        }
    }

    suspend fun searchServers(
        servers: List<ServerInfo>,
        query: String,
        sortByName: Boolean
    ): List<ServerInfo> = withContext(Dispatchers.Default) {
        val matches = servers.filter { server ->
            ensureActive()
            server.name.contains(query, ignoreCase = true)
        }
        if (sortByName) matches.sortedBy { it.name.lowercase() } else matches
    }
}
