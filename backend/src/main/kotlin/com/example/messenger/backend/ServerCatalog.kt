package com.example.messenger.backend

import com.example.messenger.server.api.ServerDetailsDto
import com.example.messenger.server.api.ServerPatch
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

// Учебный API обслуживает один аккаунт. Выход и удаление убирают сервер из его каталога.
internal class ServerCatalog(private val file: Path?) {
    @Volatile
    var servers = if (file != null && Files.exists(file)) {
        Json.decodeFromString<List<ServerDetailsDto>>(Files.readString(file))
    } else demoServers()
        private set

    @Synchronized
    fun applyChanges(changes: Map<Int, ServerPatch>) {
        require(changes.keys.all { it in 1..15 })
        val next = servers.mapNotNull { details ->
            val patch = changes[details.server.id] ?: return@mapNotNull details
            if (patch.hidden) null else details.updated(patch)
        }
        if (next == servers) return
        if (file != null) {
            val temp = file.resolveSibling("${file.fileName}.tmp")
            Files.writeString(temp, Json.encodeToString(next))
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        servers = next
    }
}

private fun ServerDetailsDto.updated(patch: ServerPatch): ServerDetailsDto {
    val role = members.first { it.id == 1 }.role
    require(role == "OWNER" || role == "ADMIN")
    val title = patch.name ?: server.name
    require(title.isNotBlank() && title.length <= 100)
    val byId = channels.associateBy { it.id }.toMutableMap()
    for ((id, channel) in patch.channels) {
        if (channel == null) byId.remove(id) else {
            require(channel.id == id && id > 0 && channel.name.isNotBlank() &&
                channel.category.isNotBlank() && channel.type in listOf("TEXT", "VOICE"))
            byId[id] = channel
        }
    }
    val updated = members.mapNotNull { member ->
        if (member.id !in patch.roles) return@mapNotNull member
        require(member.id != 1 && member.role != "OWNER")
        val value = patch.roles[member.id]
        require(role == "OWNER" || (member.role == "MEMBER" && value == null))
        if (value == null) null else {
            require(value == "ADMIN" || value == "MEMBER")
            member.copy(role = value)
        }
    }
    return ServerDetailsDto(server.copy(name = title, memberCount = updated.size), byId.values.toList(), updated)
}
